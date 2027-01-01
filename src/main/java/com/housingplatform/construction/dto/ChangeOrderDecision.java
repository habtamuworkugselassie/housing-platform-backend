package com.housingplatform.construction.dto;

import jakarta.validation.constraints.NotNull;

/** Approves or rejects a proposed change order, with an optional note. */
public record ChangeOrderDecision(@NotNull Boolean approve, String note) {}
