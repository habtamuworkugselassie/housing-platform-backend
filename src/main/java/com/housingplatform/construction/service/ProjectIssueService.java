package com.housingplatform.construction.service;

import com.housingplatform.construction.dto.ProjectIssueRequest;
import com.housingplatform.construction.dto.ProjectIssueResponse;
import java.util.List;
import java.util.UUID;

/**
 * A construction project's issues, risks, blockers and change requests. Access follows the project.
 */
public interface ProjectIssueService {

    /** Newest first. */
    List<ProjectIssueResponse> getIssues(UUID projectId);

    /** Reported by the caller. */
    ProjectIssueResponse create(UUID projectId, ProjectIssueRequest request);

    ProjectIssueResponse update(UUID projectId, UUID issueId, ProjectIssueRequest request);

    void delete(UUID projectId, UUID issueId);
}
