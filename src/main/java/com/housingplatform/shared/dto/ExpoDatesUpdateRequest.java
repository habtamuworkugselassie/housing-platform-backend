package com.housingplatform.shared.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

@Schema(description = "The first and last day of the Expo")
public record ExpoDatesUpdateRequest(@NotNull LocalDate startDate, @NotNull LocalDate endDate) {}
