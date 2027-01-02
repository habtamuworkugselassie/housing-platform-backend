package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ConstructionDailyLog;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Data;

@Data
public class DailyLogRequest {

    @NotNull(message = "Choose the day")
    private LocalDate logDate;

    private ConstructionDailyLog.Weather weather;

    @Min(0)
    private Integer workersOnSite;

    @NotBlank(message = "Write the work done")
    private String workDone;

    private String delays;
    private String incidents;
    private String visitors;
    private String notes;
}
