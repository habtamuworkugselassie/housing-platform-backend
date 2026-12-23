package com.housingplatform.admin.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class AppDebugDtos {

    private AppDebugDtos() {}

    /** Whether phones are asked to report their failures, and how many reports are kept. */
    public record State(boolean on, long failures) {}

    public record Switch(@NotNull Boolean on) {}

    /** What one phone sends at a time: who it is, then its failures. */
    public record Batch(
            String appVersion,
            String appBuild,
            String platform,
            String osVersion,
            String language,
            String installId,
            @NotNull @Size(max = 100) List<@Valid Item> failures) {}

    public record Item(
            LocalDateTime occurredAt,
            String kind,
            String method,
            String path,
            Integer status,
            Integer durationMs,
            String message,
            String detail) {}

    /** {@code on} tells the phone whether to go on collecting. */
    public record Receipt(boolean on, int kept) {}

    public record Row(
            UUID id,
            LocalDateTime occurredAt,
            LocalDateTime receivedAt,
            String kind,
            String method,
            String path,
            Integer status,
            Integer durationMs,
            String message,
            String detail,
            String appVersion,
            String appBuild,
            String platform,
            String osVersion,
            String language,
            String installId) {}
}
