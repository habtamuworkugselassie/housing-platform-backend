package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ConstructionDailyLog;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class DailyLogResponse {
    private UUID id;
    private UUID projectId;
    private LocalDate logDate;
    private ConstructionDailyLog.Weather weather;
    private Integer workersOnSite;
    private String workDone;
    private String delays;
    private String incidents;
    private String visitors;
    private String notes;
    private UUID authorId;
    private String authorName;
}
