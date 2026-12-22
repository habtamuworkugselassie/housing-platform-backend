package com.housingplatform.admin.dto;

import java.time.LocalDateTime;
import java.util.List;

public final class UiTranslationDtos {

    private UiTranslationDtos() {}

    /** One sentence and its translation, as the admin screen lists it. */
    public record Entry(
            String locale,
            String source,
            String translation,
            String origin,
            LocalDateTime updatedAt) {}

    /** Sentences that have no translation anywhere, for the machine to translate. */
    public record MachineRequest(String locale, List<String> sources) {}

    /** How many sentences the machine now works on, and whether a machine is set up at all. */
    public record MachineAnswer(int queued, boolean machineConfigured) {}

    /** Sets the translation of a sentence; an empty translation removes it. */
    public record SaveRequest(String locale, String source, String translation) {}
}
