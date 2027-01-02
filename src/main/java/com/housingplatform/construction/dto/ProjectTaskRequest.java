package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectTask;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Data;

@Data
public class ProjectTaskRequest {

    @NotNull(message = "Choose a phase")
    private UUID phaseId;

    @NotBlank(message = "Task name is required")
    @Size(max = 255)
    private String name;

    private String description;

    private ProjectTask.TaskStatus status;

    private ProjectTask.TaskPriority priority;

    /** An active member of the project's team, or none. */
    private UUID assignedTo;

    private LocalDate startDate;

    private LocalDate dueDate;

    @DecimalMin("0")
    private BigDecimal estimatedHours;

    @DecimalMin("0")
    private BigDecimal actualHours;

    @Min(0)
    @Max(100)
    private Integer completionPercentage;

    private String notes;

    /** The main task this one is part of (one level: a sub-task has no sub-tasks). */
    private UUID parentTaskId;
}
