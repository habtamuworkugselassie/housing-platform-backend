package com.housingplatform.exhibition.dto;

import jakarta.validation.constraints.Size;

/** An admin's decision on a report: take the broadcast down, or dismiss the report. */
public record LiveReportDecision(
        boolean takeDown,
        @Size(max = 500, message = "Keep the note under 500 characters") String note) {}
