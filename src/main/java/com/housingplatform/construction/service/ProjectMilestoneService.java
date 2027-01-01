package com.housingplatform.construction.service;

import com.housingplatform.construction.dto.ProjectMilestoneRequest;
import com.housingplatform.construction.dto.ProjectMilestoneResponse;
import java.util.List;
import java.util.UUID;

/** A construction project's key dates. Access follows the project. */
public interface ProjectMilestoneService {

    /** By target date. */
    List<ProjectMilestoneResponse> getMilestones(UUID projectId);

    ProjectMilestoneResponse create(UUID projectId, ProjectMilestoneRequest request);

    ProjectMilestoneResponse update(
            UUID projectId, UUID milestoneId, ProjectMilestoneRequest request);

    void delete(UUID projectId, UUID milestoneId);
}
