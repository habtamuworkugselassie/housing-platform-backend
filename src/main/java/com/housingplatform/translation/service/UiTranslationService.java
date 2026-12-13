package com.housingplatform.translation.service;

import com.housingplatform.translation.dto.UiTranslationDtos.Entry;
import java.util.List;
import java.util.Map;

/** Translations of the site's own text that admins maintain in the portal. */
public interface UiTranslationService {

    /** English sentence to its translation, for one language: what the site loads. */
    Map<String, String> dictionary(String locale);

    /** Every saved translation of one language, newest first. */
    List<Entry> list(String locale);

    /**
     * Saves the translation of a sentence, replacing an earlier one. An empty translation removes
     * it, so the site goes back to the translation it ships with (or to English).
     *
     * @return the saved entry, or null when it was removed
     */
    Entry save(String locale, String source, String translation);
}
