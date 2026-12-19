package com.housingplatform.translation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.repository.MarketCategoryRepository;
import com.housingplatform.translation.domain.ContentTranslation;
import com.housingplatform.translation.domain.ContentTranslation.Status;
import com.housingplatform.translation.repository.ContentTranslationRepository;
import com.housingplatform.translation.service.ContentTranslationService;
import com.housingplatform.translation.service.MachineTranslator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Text people typed in English is shown in Amharic to a reader who asks for it, without the stored
 * text ever changing.
 */
@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ContentTranslationIT extends BaseIntegrationTest {

    @Autowired ContentTranslationService translations;
    @Autowired ContentTranslationRepository repository;
    @Autowired MarketCategoryRepository categories;
    @Autowired ObjectMapper json;
    @Autowired MockMvc mockMvc;
    @MockBean MachineTranslator machine;

    private UUID categoryId;

    @BeforeEach
    void empty() {
        repository.deleteAll();
    }

    @AfterEach
    void clean() {
        repository.deleteAll();
        if (categoryId != null) categories.deleteById(categoryId);
    }

    private JsonNode listing() throws Exception {
        return json.readTree(
                """
                {"content":[{"title":"Third-floor shop, 64 m²","description":"A shop on the third floor.",
                  "name":"Merit Piassa Shops","city":"Hawassa","slug":"third-floor-shop",
                  "status":"AVAILABLE","website":"https://example.com",
                  "amenities":["Two lifts","Parking"]},
                 {"descriptionEn":"Copper cable.","descriptionAm":"የመዳብ ገመድ።"}]}
                """);
    }

    @Test
    void textIsQueuedFirstThenShownInAmharicOnceTheMachineHasTranslatedIt() throws Exception {
        JsonNode first = listing();
        translations.localize(first, "am");

        // Nothing is known yet: the reader sees the English, and the typed text waits.
        assertThat(first.at("/content/0/title").asText()).isEqualTo("Third-floor shop, 64 m²");
        assertThat(repository.findAll())
                .extracting(ContentTranslation::getSourceText)
                .containsExactlyInAnyOrder(
                        "Third-floor shop, 64 m²",
                        "A shop on the third floor.",
                        "Hawassa",
                        "Two lifts",
                        "Parking");
        assertThat(repository.findAll()).allMatch(r -> r.getStatus() == Status.PENDING);

        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), any()))
                .thenAnswer(
                        call ->
                                ((List<String>) call.getArgument(1))
                                        .stream().map(t -> "አማ: " + t).toList());
        assertThat(translations.translatePending()).isEqualTo(5);

        JsonNode second = listing();
        translations.localize(second, "am");
        assertThat(second.at("/content/0/title").asText()).isEqualTo("አማ: Third-floor shop, 64 m²");
        assertThat(second.at("/content/0/city").asText()).isEqualTo("አማ: Hawassa");
        assertThat(second.at("/content/0/amenities/1").asText()).isEqualTo("አማ: Parking");
        // A name, a link, a code and a field whose Amharic the seller typed are left alone.
        assertThat(second.at("/content/0/name").asText()).isEqualTo("Merit Piassa Shops");
        assertThat(second.at("/content/0/slug").asText()).isEqualTo("third-floor-shop");
        assertThat(second.at("/content/0/status").asText()).isEqualTo("AVAILABLE");
        assertThat(second.at("/content/0/website").asText()).isEqualTo("https://example.com");
        assertThat(second.at("/content/1/descriptionEn").asText()).isEqualTo("Copper cable.");
    }

    @Test
    void anAnswerThatIsNotAmharicIsNotShownAndTheRowFailsAfterAFewTries() throws Exception {
        translations.lookupAndQueue("am", List.of("Two lifts"));
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), any())).thenReturn(List.of("Two lifts"));

        for (int i = 0; i < 5; i++) translations.translatePending();

        assertThat(repository.findAll()).allMatch(r -> r.getStatus() == Status.FAILED);
        assertThat(translations.lookupAndQueue("am", List.of("Two lifts"))).isEmpty();
    }

    @Test
    void withNoTranslationServiceNothingIsTranslatedAndNothingBreaks() {
        translations.lookupAndQueue("am", List.of("Two lifts"));
        when(machine.isConfigured()).thenReturn(false);

        assertThat(translations.translatePending()).isZero();
        assertThat(repository.findAll()).allMatch(r -> r.getStatus() == Status.PENDING);
    }

    @Test
    void anAdminsWordingReplacesTheMachinesAndAnEmptyOneSendsItBack() {
        translations.lookupAndQueue("am", List.of("Two lifts"));
        UUID id = repository.findAll().get(0).getId();

        translations.save(id, "ሁለት ሊፍቶች");
        assertThat(translations.lookupAndQueue("am", List.of("Two lifts")))
                .containsEntry("Two lifts", "ሁለት ሊፍቶች");
        assertThat(translations.list("am", "DONE", "lifts").entries())
                .singleElement()
                .satisfies(e -> assertThat(e.origin()).isEqualTo("ADMIN"));

        translations.save(id, " ");
        assertThat(translations.lookupAndQueue("am", List.of("Two lifts"))).isEmpty();
        assertThat(translations.list("am", null, null).pending()).isEqualTo(1);
    }

    @Test
    void aReadWithTheLanguageHeaderIsInAmharicAndTheSameReadWithoutItIsNot() throws Exception {
        MarketCategory category =
                categories.saveAndFlush(
                        MarketCategory.builder()
                                .slug("it-" + UUID.randomUUID())
                                .nameEn("Roofing sheets for testing")
                                .build());
        categoryId = category.getId();
        translations.lookupAndQueue("am", List.of("Roofing sheets for testing"));
        translations.save(repository.findAll().get(0).getId(), "የጣሪያ ቆርቆሮ");

        String path = "$..[?(@.slug=='" + category.getSlug() + "')].nameEn";
        mockMvc.perform(get("/api/v1/market/categories").header("X-Content-Language", "am"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(path).value("የጣሪያ ቆርቆሮ"));
        mockMvc.perform(get("/api/v1/market/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(path).value("Roofing sheets for testing"));
        // What is stored is untouched.
        assertThat(categories.findById(categoryId).orElseThrow().getNameEn())
                .isEqualTo("Roofing sheets for testing");
    }
}
