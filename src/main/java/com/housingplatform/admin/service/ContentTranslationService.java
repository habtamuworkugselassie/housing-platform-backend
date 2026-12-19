package com.housingplatform.admin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentList;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Typed content in the reader's language. The stored text is never changed: a public page or the
 * app asks for a language ({@code X-Content-Language: am}) and gets the translation in its place.
 * Which languages, which kinds of text and when the machine is asked are settings ({@link
 * ContentTranslationConfig}).
 */
public interface ContentTranslationService {

    /** The header a reader's page or app sends to get typed content in its language. */
    String HEADER = "X-Content-Language";

    boolean supports(String locale);

    /**
     * The known translations of these texts (English to translation). A text with none yet is
     * translated on the spot when that is switched on and there is time; otherwise it is queued and
     * left out, so the reader sees the English until it is ready.
     */
    Map<String, String> lookupAndQueue(String locale, Collection<String> texts);

    /** Replaces the typed text in a response by its translation, where one is known. */
    void localize(JsonNode body, String locale);

    /**
     * A record was just created or edited: its text is queued for every language and the machine is
     * asked at once, in the background, so it is ready before a reader opens it.
     */
    void queueSaved(JsonNode body);

    /** Translates a batch of the waiting rows; returns how many were done. */
    int translatePending();

    /** Asks the machine for everything that waits, in the background, without waiting for it. */
    void translateSoon();

    ContentList list(String locale, String status, String query);

    /** An admin's wording; an empty one sends the row back to the machine. */
    ContentEntry save(UUID id, String translation);
}
