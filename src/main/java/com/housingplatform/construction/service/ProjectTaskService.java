package com.housingplatform.construction.service;

import com.housingplatform.construction.domain.ProjectTask;
import com.housingplatform.construction.dto.ProjectTaskChoices;
import com.housingplatform.construction.dto.ProjectTaskRequest;
import com.housingplatform.construction.dto.ProjectTaskResponse;
import java.util.List;
import java.util.UUID;

/** The tasks of a construction project's phases. Access follows the project. */
public interface ProjectTaskService {

    List<ProjectTaskResponse> getTasks(UUID projectId);

    ProjectTaskResponse createTask(UUID projectId, ProjectTaskRequest request);

    ProjectTaskResponse updateTask(UUID projectId, UUID taskId, ProjectTaskRequest request);

    ProjectTaskResponse updateStatus(UUID projectId, UUID taskId, ProjectTask.TaskStatus status);

    void deleteTask(UUID projectId, UUID taskId);

    ProjectTaskChoices choices();
}
