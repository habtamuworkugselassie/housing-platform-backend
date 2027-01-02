package com.housingplatform.construction.service;

import com.housingplatform.construction.domain.ProjectTask;
import com.housingplatform.construction.dto.ProjectTaskRequest;
import com.housingplatform.construction.dto.ProjectTaskResponse;
import java.util.List;
import java.util.UUID;

/**
 * The tasks of a construction project's phases. Access follows the project. A phase that has tasks
 * takes its progress from them.
 */
public interface ProjectTaskService {

    List<ProjectTaskResponse> getTasks(UUID projectId);

    /** The caller's own tasks in every project they can open: unfinished first, by due date. */
    List<ProjectTaskResponse> myTasks();

    ProjectTaskResponse createTask(UUID projectId, ProjectTaskRequest request);

    ProjectTaskResponse updateTask(UUID projectId, UUID taskId, ProjectTaskRequest request);

    ProjectTaskResponse updateStatus(UUID projectId, UUID taskId, ProjectTask.TaskStatus status);

    /** Deletes the task and its sub-tasks. */
    void deleteTask(UUID projectId, UUID taskId);
}
