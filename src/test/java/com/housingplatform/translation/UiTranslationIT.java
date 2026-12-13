package com.housingplatform.translation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.translation.service.UiTranslationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** A sentence typed in Settings > Translations is what the site then loads. */
@AutoConfigureMockMvc
class UiTranslationIT extends BaseIntegrationTest {

    @Autowired UiTranslationService translations;
    @Autowired MockMvc mockMvc;

    @Test
    void aSavedTranslationIsServedReplacedAndRemoved() throws Exception {
        String sentence = "Write a Review " + System.nanoTime();
        translations.save("am", "  " + sentence + " ", "ግምገማ ይጻፉ");
        assertThat(translations.dictionary("am")).containsEntry(sentence, "ግምገማ ይጻፉ");

        // Saving the same sentence again replaces it: one entry, not two.
        translations.save("am", sentence, "ግምገማ ጻፍ");
        assertThat(translations.list("am")).filteredOn(e -> e.source().equals(sentence)).hasSize(1);
        assertThat(translations.dictionary("am")).containsEntry(sentence, "ግምገማ ጻፍ");

        // What the site loads, with no sign-in.
        mockMvc.perform(get("/api/v1/public/translations/am"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['" + sentence + "']").value("ግምገማ ጻፍ"));

        // An empty translation removes it.
        assertThat(translations.save("am", sentence, "  ")).isNull();
        assertThat(translations.dictionary("am")).doesNotContainKey(sentence);
    }

    @Test
    void aLongSentenceIsStoredWhole() {
        String sentence = "Long ".repeat(300).trim() + System.nanoTime();
        translations.save("am", sentence, "ረጅም");
        assertThat(translations.dictionary("am")).containsEntry(sentence, "ረጅም");
        translations.save("am", sentence, "");
    }

    @Test
    void anUnknownLanguageAndAMissingSentenceAreRefused() {
        assertThatThrownBy(() -> translations.save("fr", "Hello", "Bonjour"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> translations.save("am", "  ", "x"))
                .isInstanceOf(BusinessException.class);
        // A language the site does not offer simply has no dictionary.
        assertThat(translations.dictionary("fr")).isEmpty();
    }
}
