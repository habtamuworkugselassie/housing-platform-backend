package com.housingplatform.admin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentList;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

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
     * queued; it is translated on the spot when that is switched on and there is time, and
     * otherwise left out, so the reader sees the English until it is ready.
     */
    Map<String, String> lookupAndQueue(String locale, Collection<String> texts);

    /**
     * Replaces typed text in a response by its translation. Only text that came from an entity
     * field an admin switched on is known here, so nothing else in the response changes.
     */
    void localize(JsonNode body, String locale);

    /**
     * Text of an entity field that is switched on was just saved (a property's title, say). It is
     * queued for every language and the machine is asked at once, in the background.
     */
    void textsSaved(Collection<String> texts);

    /** Queues, for every language, the text the switched-on entity fields hold today. */
    int queueExisting();

    /**
     * {@link #queueExisting()} and then the machine, in the background: after a field or a language
     * is added.
     */
    void queueExistingSoon();

    /** Translates a batch of the waiting rows; returns how many were done. */
    int translatePending();

    /** Asks the machine for everything that waits, in the background, without waiting for it. */
    void translateSoon();

    /** How many texts wait for the machine, in every language. */
    long waiting();

    /** How far the machine is, in every language: waiting, translated, failed. */
    java.util.Map<String, Long> progress();

    /**
     * One page of typed content and its translation. {@code status} is a status, {@code MISSING}
     * for everything without a translation (waiting or failed), or empty for all; {@code origin} is
     * who translated it, or empty; the search looks in the English and in the translation. The
     * whole table is searched, not the newest rows only.
     */
    ContentList list(String locale, String status, String origin, String query, Pageable page);

    /**
     * Asks the machine again for one text, now, and says why when it still cannot be translated.
     * The text waits again whatever the outcome.
     */
    ContentEntry retry(UUID id);

    /**
     * Sends everything that could not be translated back to the machine and asks for all that
     * waits, in the background; returns how many were sent back.
     */
    int retryAll();

    /** An admin's wording; an empty one sends the row back to the machine. */
    ContentEntry save(UUID id, String translation);
}
