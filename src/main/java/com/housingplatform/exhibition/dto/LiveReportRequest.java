package com.housingplatform.exhibition.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What a viewer sends to report a broadcast: one of the reasons, and optionally what they saw. */
public record LiveReportRequest(
        @NotBlank(message = "Choose a reason") String reason,
        @Size(max = 1000, message = "Keep the details under 1000 characters") String details) {}
