package com.housingplatform.translation.dto;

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

    /** What the admin screen shows: the rows, and how many wait or failed. */
    public record ContentList(
            List<ContentEntry> entries, long pending, long failed, boolean machineConfigured) {}

    /** An admin's wording for one row; an empty one sends it back to the machine. */
    public record ContentSaveRequest(String translation) {}
}
