package com.housingplatform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.admin.domain.ContentTranslation;
import com.housingplatform.admin.domain.ContentTranslation.Status;
import com.housingplatform.admin.dto.ContentTranslationDtos.Language;
import com.housingplatform.admin.dto.ContentTranslationDtos.SettingsEntry;
import com.housingplatform.admin.repository.ContentTranslationRepository;
import com.housingplatform.admin.service.ContentTranslationConfig;
import com.housingplatform.admin.service.ContentTranslationService;
import com.housingplatform.admin.service.MachineTranslator;
import com.housingplatform.admin.service.impl.ContentTranslationServiceImpl;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.repository.MarketCategoryRepository;
import com.housingplatform.shared.exception.BusinessException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Text people typed in English is shown in Amharic to a reader who asks for it, without the stored
 * text ever changing.
 */
@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = "app.content-translation.background=false")
class ContentTranslationIT extends BaseIntegrationTest {

    @Autowired ContentTranslationService translations;
    @Autowired ContentTranslationConfig config;
    @Autowired ContentTranslationRepository repository;
    @Autowired MarketCategoryRepository categories;
    @Autowired ObjectMapper json;
    @Autowired MockMvc mockMvc;
    @MockBean MachineTranslator machine;

    private static final org.springframework.data.domain.Pageable PAGE =
            org.springframework.data.domain.PageRequest.of(0, 25);

    private final List<UUID> created = new ArrayList<>();

    @BeforeEach
    void empty() {
        repository.deleteAll();
        config.saveSettings(new SettingsEntry(List.of(new Language("am", "Amharic")), true, true));
        config.fields().stream()
                .filter(f -> f.enabled())
                .forEach(f -> config.setField(f.name(), false));
    }

    @AfterEach
    void clean() {
        saved().drainSaved();
        repository.deleteAll();
        created.forEach(categories::deleteById);
        created.clear();
    }

    private ContentTranslationServiceImpl saved() {
        return (ContentTranslationServiceImpl) AopTestUtils.getTargetObject(translations);
    }

    private MarketCategory category(String name) {
        MarketCategory c =
                categories.saveAndFlush(
                        MarketCategory.builder()
                                .slug("it-" + UUID.randomUUID())
                                .nameEn(name)
                                .build());
        created.add(c.getId());
        return c;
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
        // With "translate what is read" off, a read queues nothing and changes nothing.
        config.saveSettings(new SettingsEntry(List.of(new Language("am", "Amharic")), true, false));
        JsonNode untouched = listing();
        translations.localize(untouched, "am");
        assertThat(repository.findAll()).isEmpty();

        // With it on, what a visitor reads is queued by itself: sentences, names and one-word
        // labels, but not a slug, a code or a link (values the apps compare).
        config.saveSettings(new SettingsEntry(List.of(new Language("am", "Amharic")), true, true));
        JsonNode first = listing();
        translations.localize(first, "am");
        assertThat(repository.findAll())
                .extracting(r -> r.getSourceText())
                .containsExactlyInAnyOrder(
                        "Third-floor shop, 64 m²",
                        "A shop on the third floor.",
                        "Merit Piassa Shops",
                        "Two lifts",
                        "Hawassa",
                        "Parking");
        // Not translated yet: the reader sees the English, and the text waits.
        assertThat(first.at("/content/0/title").asText()).isEqualTo("Third-floor shop, 64 m²");

        // A switched-on field queues what it holds too, a word in small letters included.
        translations.textsSaved(List.of("Hawassa", "parking for visitors"));
        saved().drainSaved();
        assertThat(repository.findAll()).hasSize(7);
        repository.deleteAll(
                repository.findAll().stream()
                        .filter(r -> r.getSourceText().equals("parking for visitors"))
                        .toList());
        assertThat(repository.findAll()).hasSize(6);
        assertThat(repository.findAll()).allMatch(r -> r.getStatus() == Status.PENDING);

        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenAnswer(
                        call ->
                                ((List<String>) call.getArgument(2))
                                        .stream().map(t -> "አማ: " + t).toList());
        assertThat(translations.translatePending()).isEqualTo(6);

        JsonNode second = listing();
        translations.localize(second, "am");
        assertThat(second.at("/content/0/title").asText()).isEqualTo("አማ: Third-floor shop, 64 m²");
        assertThat(second.at("/content/0/city").asText()).isEqualTo("አማ: Hawassa");
        assertThat(second.at("/content/0/amenities/1").asText()).isEqualTo("አማ: Parking");
        // What was never queued (a link, a code) and a field whose Amharic the seller typed are
        // left alone.
        assertThat(second.at("/content/0/slug").asText()).isEqualTo("third-floor-shop");
        assertThat(second.at("/content/0/status").asText()).isEqualTo("AVAILABLE");
        assertThat(second.at("/content/0/website").asText()).isEqualTo("https://example.com");
        assertThat(second.at("/content/1/descriptionEn").asText()).isEqualTo("Copper cable.");
    }

    @Test
    void anAnswerThatIsNotAmharicIsNotShownAndTheRowFailsAfterAFewTries() throws Exception {
        translations.lookupAndQueue("am", List.of("Two lifts"));
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(List.of("Deux ascenseurs"));

        for (int i = 0; i < 5; i++) translations.translatePending();

        assertThat(repository.findAll()).allMatch(r -> r.getStatus() == Status.FAILED);
        assertThat(translations.lookupAndQueue("am", List.of("Two lifts"))).isEmpty();
    }

    @Test
    void whenTheServiceRefusesTheTextsKeepWaitingHoweverOftenItHappens() {
        translations.lookupAndQueue("am", List.of("Two lifts"));
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenThrow(new IllegalStateException("429 Too Many Requests"));

        for (int i = 0; i < 8; i++) assertThat(translations.translatePending()).isZero();

        // Too many requests is the service's trouble, not the text's: nothing has failed.
        assertThat(repository.findAll())
                .allMatch(r -> r.getStatus() == Status.PENDING && r.getAttempts() == 0);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aTranslationThatLosesOrChangesAPlaceholderIsNeverShown() {
        String template =
                "Dear {{buyerName}}, {{#hasDeposit}}the deposit of {{depositAmount}} is due.{{/hasDeposit}}";
        translations.lookupAndQueue("am", List.of(template));
        when(machine.isConfigured()).thenReturn(true);

        // The machine translated a placeholder's name: refused, and the text keeps waiting.
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(
                        List.of(
                                "ውድ {{የገዢስም}}፣ {{#hasDeposit}}የ{{depositAmount}} ቅድመ ክፍያ ይጠበቃል።{{/hasDeposit}}"));
        assertThat(translations.translatePending()).isZero();
        assertThat(translations.lookupAndQueue("am", List.of(template))).isEmpty();

        // With every placeholder as written, in whatever order Amharic needs, it is accepted.
        String good =
                "ውድ {{buyerName}}፣ {{#hasDeposit}}የ{{depositAmount}} ቅድመ ክፍያ ይጠበቃል።{{/hasDeposit}}";
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt())).thenReturn(List.of(good));
        assertThat(translations.translatePending()).isEqualTo(1);
        assertThat(translations.lookupAndQueue("am", List.of(template)))
                .containsEntry(template, good);

        // An admin's wording is held to the same rule, and told which ones to keep.
        UUID id = repository.findAll().get(0).getId();
        assertThatThrownBy(() -> translations.save(id, "ውድ ገዢ፣ ቅድመ ክፍያ ይጠበቃል።"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("{{buyerName}}")
                .hasMessageContaining("{{depositAmount}}");
    }

    @Test
    void anAdminCanAskAgainAndIsToldWhyItFailed() {
        String text = "A bright flat for {{buyerName}} near the park";
        translations.lookupAndQueue("am", List.of(text));
        UUID id = repository.findAll().get(0).getId();
        when(machine.isConfigured()).thenReturn(true);

        // The service refuses: the reason is told, and the text still waits.
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenThrow(new IllegalStateException("429 Too Many Requests"));
        assertThatThrownBy(() -> translations.retry(id))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("429 Too Many Requests");
        assertThat(repository.findById(id).orElseThrow().getStatus().name()).isEqualTo("PENDING");
        // It steps aside so the texts behind it are not blocked by it.
        assertThat(translations.translatePending()).isZero();

        // The machine drops a placeholder: the admin is told which one.
        org.mockito.Mockito.reset(machine);
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(List.of("ለገዢ በፓርኩ አቅራቢያ ብሩህ አፓርታማ"));
        assertThatThrownBy(() -> translations.retry(id))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("missing: {{buyerName}}");

        // It works: translated at once.
        String good = "ለ{{buyerName}} በፓርኩ አቅራቢያ ብሩህ አፓርታማ";
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt())).thenReturn(List.of(good));
        assertThat(translations.retry(id).translation()).isEqualTo(good);
        assertThat(translations.lookupAndQueue("am", List.of(text))).containsEntry(text, good);
    }

    @Test
    void aRetryStillAnswersWhenTheTextWasSavedWhileTheMachineWorked() {
        String text = "A corner shop on the ground floor";
        translations.lookupAndQueue("am", List.of(text));
        UUID id = repository.findAll().get(0).getId();
        when(machine.isConfigured()).thenReturn(true);
        // While the machine works, an admin types the wording (as the background run did in
        // production): the retry must not fail, and what was saved first stands.
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenAnswer(
                        call -> {
                            translations.save(id, "በምድር ቤት ያለ የማዕዘን ሱቅ");
                            return List.of("የማዕዘን ሱቅ");
                        });

        assertThat(translations.retry(id).translation()).isEqualTo("በምድር ቤት ያለ የማዕዘን ሱቅ");
    }

    @Test
    void aRunGoesOnPastABusyServiceAndABatchItCannotDoUntilNothingWaits() {
        List<String> texts = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) texts.add("Bright flat number " + i + " near the park");
        translations.lookupAndQueue("am", texts);
        when(machine.isConfigured()).thenReturn(true);
        java.util.concurrent.atomic.AtomicInteger calls =
                new java.util.concurrent.atomic.AtomicInteger();
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenAnswer(
                        call -> {
                            int n = calls.incrementAndGet();
                            // Busy once, and once an error about the batch itself.
                            if (n == 2)
                                throw org.springframework.web.client.HttpClientErrorException
                                        .create(
                                                org.springframework.http.HttpStatus
                                                        .TOO_MANY_REQUESTS,
                                                "Too Many Requests",
                                                new org.springframework.http.HttpHeaders(),
                                                new byte[0],
                                                null);
                            if (n == 4) throw new IllegalStateException("400 Bad Request");
                            List<String> in = call.getArgument(2);
                            return in.stream().map(t -> "ብሩህ አፓርታማ " + t.hashCode()).toList();
                        });

        ContentTranslationServiceImpl impl =
                org.springframework.test.util.AopTestUtils.getTargetObject(translations);
        int done = impl.drain(0);

        // Batches of 30: one was set aside by the batch error, the rest are done.
        assertThat(done).isGreaterThanOrEqualTo(25);
        assertThat(translations.waiting()).isEqualTo(100 - done);
        assertThat(translations.progress())
                .containsEntry("waiting", (long) (100 - done))
                .containsEntry("translated", (long) done)
                .containsEntry("failed", 0L);
        assertThat(calls.get()).isGreaterThanOrEqualTo(4);
    }

    @Test
    void aNameTheMachineLeavesInLatinLettersIsSettledAndNotAskedForAgain() {
        translations.lookupAndQueue("am", List.of("Merit Properties PLC"));
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(List.of("Merit Properties PLC"));

        assertThat(translations.translatePending()).isEqualTo(1);
        assertThat(translations.progress())
                .containsEntry("waiting", 0L)
                .containsEntry("failed", 0L);
        assertThat(translations.translatePending()).isZero();
        org.mockito.Mockito.verify(machine, org.mockito.Mockito.times(1))
                .translate(eq("am"), eq("Amharic"), any(), anyInt());
    }

    @Test
    void afterAFailedTryWhileReadingTheNextReadersDoNotAskTheMachineAgain() {
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenThrow(new IllegalStateException("429 Too Many Requests"));

        // Three page views, each with text never seen: only the first asks the machine. The
        // others leave it to the background run, so views cannot use up the service's requests.
        translations.lookupAndQueue("am", List.of("A sunny flat by the river"));
        translations.lookupAndQueue("am", List.of("A quiet office on the fifth floor"));
        translations.lookupAndQueue("am", List.of("A warehouse near the ring road"));

        org.mockito.Mockito.verify(machine, org.mockito.Mockito.times(1))
                .translate(eq("am"), eq("Amharic"), any(), anyInt());
        assertThat(translations.waiting()).isEqualTo(3);
    }

    @Test
    void anEmailAddressOrALinkInsideASentenceIsNeverTranslated() {
        String text =
                "Write to contact@meritproperties.et or see https://meritproperties.et/shops.";
        translations.lookupAndQueue("am", List.of(text, "contact@meritproperties.et"));
        // An address on its own is not text to translate at all.
        assertThat(repository.findAll()).hasSize(1);
        when(machine.isConfigured()).thenReturn(true);

        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(
                        List.of(
                                "ወደ ኮንታክት@ሜሪትፕሮፐርቲስ.et ይጻፉ ወይም https://meritproperties.et/shops ይመልከቱ።"));
        assertThat(translations.translatePending()).isZero();

        String good =
                "ወደ contact@meritproperties.et ይጻፉ ወይም https://meritproperties.et/shops ይመልከቱ።";
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt())).thenReturn(List.of(good));
        assertThat(translations.translatePending()).isEqualTo(1);
        assertThat(translations.lookupAndQueue("am", List.of(text))).containsEntry(text, good);
    }

    @Test
    void anAnswerWithLettersOfAnotherScriptIsRefused() {
        translations.lookupAndQueue("am", List.of("Blue Nile Cable"));
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(List.of("ብሉ ናይል ಕೇብል"));
        assertThat(translations.translatePending()).isZero();

        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(List.of("ብሉ ናይል ኬብል"));
        assertThat(translations.translatePending()).isEqualTo(1);
    }

    @Test
    void textSentBackToBeDoneAgainKeepsShowingItsEarlierWording() {
        translations.lookupAndQueue("am", List.of("Merit Properties PLC"));
        when(machine.isConfigured()).thenReturn(false);
        ContentTranslation row = repository.findAll().get(0);
        row.setTranslatedText("Merit Properties PLC ድርጅት");
        row.setStatus(Status.PENDING);
        repository.saveAndFlush(row);

        assertThat(translations.lookupAndQueue("am", List.of("Merit Properties PLC")))
                .containsEntry("Merit Properties PLC", "Merit Properties PLC ድርጅት");
        assertThat(translations.waiting()).isEqualTo(1);
    }

    @Test
    void everythingThatCouldNotBeTranslatedCanBeSentBackToTheMachine() {
        String text = "A quiet villa with a garden";
        translations.lookupAndQueue("am", List.of(text));
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(List.of("Une villa calme avec jardin"));
        for (int i = 0; i < 5; i++) translations.translatePending();
        assertThat(translations.list("am", "FAILED", null, "", PAGE).failed()).isEqualTo(1);

        assertThat(translations.retryAll()).isEqualTo(1);
        assertThat(translations.list("am", "", null, "", PAGE).failed()).isZero();
        assertThat(translations.list("am", "", null, "", PAGE).pending()).isEqualTo(1);
    }

    @Test
    void theListShowsEverythingWithoutATranslationAndSearchesTheWholeTable() {
        translations.lookupAndQueue(
                "am",
                List.of("Two lifts in the lobby", "A garden behind the house", "Open parking"));
        UUID done =
                repository.findAll().stream()
                        .filter(r -> r.getSourceText().startsWith("Two"))
                        .findFirst()
                        .orElseThrow()
                        .getId();
        translations.save(done, "ሁለት ሊፍቶች");

        var missing = translations.list("am", "MISSING", null, null, PAGE);
        assertThat(missing.total()).isEqualTo(2);
        assertThat(missing.entries()).allMatch(e -> e.translation() == null);
        // One row a page: the count is still of all that match.
        var first =
                translations.list(
                        "am",
                        "MISSING",
                        null,
                        null,
                        org.springframework.data.domain.PageRequest.of(0, 1));
        assertThat(first.entries()).hasSize(1);
        assertThat(first.total()).isEqualTo(2);
        assertThat(translations.list("am", null, null, "GARDEN", PAGE).entries())
                .singleElement()
                .satisfies(e -> assertThat(e.source()).isEqualTo("A garden behind the house"));
        assertThat(translations.list("am", null, "ADMIN", "ሊፍቶች", PAGE).total()).isEqualTo(1);
        assertThat(translations.list("am", null, "MACHINE", null, PAGE).total()).isZero();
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
        assertThat(translations.list("am", "DONE", null, "lifts", PAGE).entries())
                .singleElement()
                .satisfies(e -> assertThat(e.origin()).isEqualTo("ADMIN"));

        translations.save(id, " ");
        assertThat(translations.lookupAndQueue("am", List.of("Two lifts"))).isEmpty();
        assertThat(translations.list("am", null, null, null, PAGE).pending()).isEqualTo(1);
    }

    @Test
    void aReadWithTheLanguageHeaderIsInAmharicAndTheSameReadWithoutItIsNot() throws Exception {
        MarketCategory category = category("Roofing sheets for testing");
        UUID categoryId = category.getId();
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

    @Test
    @SuppressWarnings("unchecked")
    void whileReadingATextWithNoTranslationIsTranslatedOnTheSpot() throws Exception {
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenAnswer(
                        call ->
                                ((List<String>) call.getArgument(2))
                                        .stream().map(t -> "አማ: " + t).toList());

        translations.textsSaved(
                List.of(
                        "Third-floor shop, 64 m²",
                        "A shop on the third floor.",
                        "Hawassa",
                        "Two lifts",
                        "Parking"));
        saved().drainSaved();
        JsonNode first = listing();
        translations.localize(first, "am");

        // The very first reader already sees it, and it is kept for the next one.
        assertThat(first.at("/content/0/title").asText()).isEqualTo("አማ: Third-floor shop, 64 m²");
        assertThat(repository.findAll()).allMatch(r -> r.getStatus() == Status.DONE);

        config.saveSettings(new SettingsEntry(List.of(new Language("am", "Amharic")), true, false));
        translations.textsSaved(List.of("A new flat by the park"));
        saved().drainSaved();
        JsonNode other = json.readTree("{\"title\":\"A new flat by the park\"}");
        translations.localize(other, "am");
        // Switched off: the reader is not kept waiting, and the text waits for the background.
        assertThat(other.at("/title").asText()).isEqualTo("A new flat by the park");
    }

    @Test
    void savingAnEntityQueuesItsSwitchedOnFieldsForEveryLanguage() throws Exception {
        config.saveSettings(
                new SettingsEntry(
                        List.of(new Language("am", "Amharic"), new Language("om", "Afaan Oromo")),
                        true,
                        true));
        assertThat(translations.supports("om")).isTrue();
        config.setField("MarketCategory.nameEn", true);

        MarketCategory c = category("Roofing sheets for the test");
        saved().drainSaved();

        // The name is queued; the slug, a field that is switched off, is not.
        assertThat(repository.findAll())
                .extracting(r -> r.getLocale() + ":" + r.getSourceText())
                .containsExactlyInAnyOrder(
                        "am:Roofing sheets for the test", "om:Roofing sheets for the test");

        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("om"), eq("Afaan Oromo"), any(), anyInt()))
                .thenReturn(List.of("Qorqoorroo baaxii qormaataaf"));
        when(machine.translate(eq("am"), eq("Amharic"), any(), anyInt()))
                .thenReturn(List.of("ለሙከራ የጣሪያ ቆርቆሮ"));
        translations.translatePending();
        translations.translatePending();
        assertThat(translations.lookupAndQueue("om", List.of("Roofing sheets for the test")))
                .containsEntry("Roofing sheets for the test", "Qorqoorroo baaxii qormaataaf");

        // Editing it queues the new wording.
        c.setNameEn("Roofing sheets, edited");
        categories.saveAndFlush(c);
        saved().drainSaved();
        assertThat(repository.findAll())
                .extracting(ContentTranslation::getSourceText)
                .contains("Roofing sheets, edited");

        config.saveSettings(new SettingsEntry(List.of(new Language("am", "Amharic")), false, true));
        assertThat(translations.supports("om")).isFalse();
        category("Never queued while saving is off");
        saved().drainSaved();
        assertThat(repository.findAll())
                .extracting(ContentTranslation::getSourceText)
                .doesNotContain("Never queued while saving is off");
    }

    @Test
    void theFieldsComeFromTheEntitiesAndNoneIsOnUntilAnAdminSaysSo() {
        // Read from the entities, one switch per record type; nothing is named in the code.
        assertThat(config.fields())
                .extracting(f -> f.name())
                .contains(
                        "Property.title",
                        "Building.description",
                        "Tender.title",
                        "MarketCategory.nameEn",
                        "Organization.description")
                .noneMatch(
                        n -> n.startsWith("ContentTranslation") || n.startsWith("UiTranslation"));
        assertThat(config.fields()).noneMatch(f -> f.enabled());

        category("Stays as it was typed");
        saved().drainSaved();
        assertThat(repository.findAll()).isEmpty();

        // Switched on, what the field already holds is queued without saving anything again.
        config.setField("MarketCategory.nameEn", true);
        assertThat(config.enabledFields()).containsExactly("MarketCategory.nameEn");
        translations.queueExisting();
        assertThat(repository.findAll())
                .extracting(ContentTranslation::getSourceText)
                .contains("Stays as it was typed");
    }
}
