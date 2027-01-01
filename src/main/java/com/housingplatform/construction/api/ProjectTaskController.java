package com.housingplatform.construction.api;

import com.housingplatform.construction.domain.ProjectTask;
import com.housingplatform.construction.dto.ProjectTaskChoices;
import com.housingplatform.construction.dto.ProjectTaskRequest;
import com.housingplatform.construction.dto.ProjectTaskResponse;
import com.housingplatform.construction.service.ProjectTaskService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/construction-projects/{projectId}/tasks")
@Tag(name = "Construction Project Tasks", description = "The tasks of a project's phases")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class ProjectTaskController {

    private final ProjectTaskService taskService;

    @GetMapping
    @Operation(summary = "Every task of the project, phase by phase")
    public List<ProjectTaskResponse> getTasks(@PathVariable UUID projectId) {
        return taskService.getTasks(projectId);
    }

    @GetMapping("/choices")
    @Operation(summary = "The statuses, priorities and team roles a form offers")
    public ProjectTaskChoices choices(@PathVariable UUID projectId) {
        return taskService.choices();
    }

    @PostMapping
    @Operation(summary = "Add a task to a phase")
    public ResponseEntity<ProjectTaskResponse> createTask(
            @PathVariable UUID projectId, @Valid @RequestBody ProjectTaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(taskService.createTask(projectId, request));
    }

    @PutMapping("/{taskId}")
    @Operation(summary = "Edit a task")
    public ProjectTaskResponse updateTask(
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @Valid @RequestBody ProjectTaskRequest request) {
        return taskService.updateTask(projectId, taskId, request);
    }

    @PutMapping("/{taskId}/status")
    @Operation(summary = "Move a task to another status")
    public ProjectTaskResponse updateStatus(
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @RequestParam ProjectTask.TaskStatus status) {
        return taskService.updateStatus(projectId, taskId, status);
    }

    @DeleteMapping("/{taskId}")
    @Operation(summary = "Delete a task")
    public ResponseEntity<Void> deleteTask(
            @PathVariable UUID projectId, @PathVariable UUID taskId) {
        taskService.deleteTask(projectId, taskId);
        return ResponseEntity.noContent().build();
    }
}
