package com.housingplatform.admin.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class ContentTranslationDtos {

    private ContentTranslationDtos() {}

    /** One piece of typed text and its translation, as the admin screen lists it. */
    public record ContentEntry(
            UUID id,
            String locale,
            String source,
            String translation,
            String status,
            String origin,
            LocalDateTime updatedAt) {}

    /**
     * What the admin screen shows: one page of the rows that match, how many match in all, and how
     * many wait or failed whatever the search.
     */
    public record ContentList(
            List<ContentEntry> entries,
            int page,
            long total,
            long pending,
            long failed,
            boolean machineConfigured) {}

    /** One language content is translated into. */
    public record Language(String code, String name) {}

    /** How content is translated: the languages and when the machine is asked. */
    public record SettingsEntry(
            List<Language> languages, boolean translateOnSave, boolean translateOnRead) {}

    /** A kind of text the public pages read, and whether it is translated. */
    public record FieldEntry(String name, boolean enabled, String sample) {}

    /** Switches a field on or off. */
    public record FieldRequest(boolean enabled) {}

    /** An admin's wording for one row; an empty one sends it back to the machine. */
    public record ContentSaveRequest(String translation) {}
}
