package com.housingplatform.translation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.housingplatform.translation.dto.ContentTranslationDtos.ContentEntry;
import com.housingplatform.translation.dto.ContentTranslationDtos.ContentList;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Amharic for text people typed in English. The stored text is never changed: a public page or the
 * app asks for Amharic ({@code X-Content-Language: am}) and gets the translation in its place.
 */
public interface ContentTranslationService {

    /** The header a reader's page or app sends to get typed content in its language. */
    String HEADER = "X-Content-Language";

    boolean supports(String locale);

    /**
     * The known translations of these texts (English to translation). A text that has none yet is
     * queued for the machine and left out, so the reader sees the English until it is ready.
     */
    Map<String, String> lookupAndQueue(String locale, Collection<String> texts);

    /**
     * Replaces the typed text in a response (titles, descriptions, addresses) by its translation.
     */
    void localize(JsonNode body, String locale);

    /** Translates a batch of the waiting rows; returns how many were done. */
    int translatePending();

    ContentList list(String locale, String status, String query);

    /** An admin's wording; an empty one sends the row back to the machine. */
    ContentEntry save(UUID id, String translation);
}
