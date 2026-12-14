package com.housingplatform.translation.dto;

import java.time.LocalDateTime;

public final class UiTranslationDtos {

    private UiTranslationDtos() {}

    /** One sentence and its translation, as the admin screen lists it. */
    public record Entry(
            String locale, String source, String translation, LocalDateTime updatedAt) {}

    /** Sets the translation of a sentence; an empty translation removes it. */
    public record SaveRequest(String locale, String source, String translation) {}
}
