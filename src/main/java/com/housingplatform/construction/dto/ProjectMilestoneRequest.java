package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectMilestone;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Data;

@Data
public class ProjectMilestoneRequest {

    @NotBlank(message = "Milestone name is required")
    @Size(max = 255)
    private String name;

    private String description;

    @NotNull(message = "Choose the target date")
    private LocalDate targetDate;

    private LocalDate actualDate;

    private ProjectMilestone.MilestoneStatus status;

    /** Optional: the phase it closes. */
    private UUID phaseId;

    private Boolean critical;

    @Min(0)
    @Max(100)
    private Integer completionPercentage;

    private String notes;
}
