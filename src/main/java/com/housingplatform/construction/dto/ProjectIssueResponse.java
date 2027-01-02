package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectIssue;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ProjectIssueResponse {
    private UUID id;
    private UUID projectId;
    private UUID phaseId;
    private String phaseName;
    private String title;
    private String description;
    private ProjectIssue.IssueType type;
    private ProjectIssue.IssueSeverity severity;
    private ProjectIssue.IssueStatus status;
    private ProjectIssue.IssuePriority priority;
    private UUID reportedBy;
    private String reporterName;
    private UUID assignedTo;
    private String assigneeName;
    private LocalDate dueDate;
    private LocalDate resolvedDate;
    private String resolution;
    private String impact;
    private String mitigationPlan;

    /** Past its due date and still open or in progress. */
    private boolean overdue;

    private LocalDateTime createdAt;
}
