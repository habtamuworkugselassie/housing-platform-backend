package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectMilestone;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ProjectMilestoneResponse {
    private UUID id;
    private UUID projectId;
    private UUID phaseId;
    private String phaseName;
    private String name;
    private String description;
    private LocalDate targetDate;
    private LocalDate actualDate;
    private ProjectMilestone.MilestoneStatus status;
    private boolean critical;
    private Integer completionPercentage;
    private String notes;

    /** Its target date has passed and it is neither achieved nor cancelled. */
    private boolean overdue;
}
