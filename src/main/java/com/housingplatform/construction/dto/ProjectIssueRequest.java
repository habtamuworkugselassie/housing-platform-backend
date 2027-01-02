package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectIssue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Data;

@Data
public class ProjectIssueRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 255)
    private String title;

    @NotBlank(message = "Describe the issue")
    private String description;

    private ProjectIssue.IssueType type;

    private ProjectIssue.IssueSeverity severity;

    private ProjectIssue.IssueStatus status;

    private ProjectIssue.IssuePriority priority;

    private UUID phaseId;

    /** An active member of the project's team, or none. */
    private UUID assignedTo;

    private LocalDate dueDate;

    private String resolution;

    private String impact;

    private String mitigationPlan;
}
