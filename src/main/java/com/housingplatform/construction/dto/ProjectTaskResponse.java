package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectTask;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ProjectTaskResponse {
    private UUID id;
    private UUID projectId;
    private String projectName;
    private UUID phaseId;
    private String phaseName;
    private String name;
    private String description;
    private ProjectTask.TaskStatus status;
    private ProjectTask.TaskPriority priority;
    private UUID assignedTo;
    private String assigneeName;
    private LocalDate startDate;
    private LocalDate dueDate;
    private LocalDate completedDate;
    private BigDecimal estimatedHours;
    private BigDecimal actualHours;
    private Integer completionPercentage;
    private String notes;
    private UUID parentTaskId;
    private String parentTaskName;

    /** Past its due date and not completed or cancelled, by the platform's today. */
    private boolean overdue;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
