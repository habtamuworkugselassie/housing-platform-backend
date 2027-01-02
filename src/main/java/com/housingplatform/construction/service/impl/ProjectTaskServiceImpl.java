package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionPhase;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.ProjectTask;
import com.housingplatform.construction.dto.ProjectTaskRequest;
import com.housingplatform.construction.dto.ProjectTaskResponse;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.repository.ProjectTaskRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.construction.service.ProjectTaskService;
import com.housingplatform.identity.domain.User;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PlatformTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectTaskServiceImpl implements ProjectTaskService {

    static final String TARGET = "ProjectTask";

    private final ProjectTaskRepository taskRepository;
    private final ConstructionPhaseRepository phaseRepository;
    private final ProjectWorkSupport support;
    private final ConstructionAccessGuard accessGuard;

    @Override
    @Transactional(readOnly = true)
    public List<ProjectTaskResponse> getTasks(UUID projectId) {
        accessGuard.requireProject(projectId);
        List<ProjectTask> tasks = taskRepository.findByProjectId(projectId);
        return respond(
                tasks.stream()
                        .sorted(
                                Comparator.comparing(
                                                (ProjectTask t) -> seq(t.getPhase().getSequence()))
                                        .thenComparing(t -> seq(t.getSequence()))
                                        .thenComparing(
                                                ProjectTask::getCreatedAt,
                                                Comparator.nullsLast(LocalDateTime::compareTo)))
                        .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectTaskResponse> myTasks() {
        UUID me = accessGuard.currentUserId();
        if (me == null) {
            return List.of();
        }
        return respond(
                taskRepository.findByAssignedTo(me).stream()
                        // Someone taken off a team keeps their finished tasks, not the project.
                        .filter(t -> accessGuard.canAccessProject(t.getPhase().getProject()))
                        .sorted(
                                Comparator.comparing((ProjectTask t) -> !open(t))
                                        .thenComparing(
                                                ProjectTask::getDueDate,
                                                Comparator.nullsLast(LocalDate::compareTo))
                                        .thenComparing(
                                                ProjectTask::getCreatedAt,
                                                Comparator.nullsLast(LocalDateTime::compareTo)))
                        .toList());
    }

    @Override
    public ProjectTaskResponse createTask(UUID projectId, ProjectTaskRequest request) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        ProjectTask task = ProjectTask.builder().build();
        apply(task, projectId, request);
        applyStatus(
                task,
                request.getStatus() != null ? request.getStatus() : ProjectTask.TaskStatus.TODO);
        ProjectTask saved = taskRepository.save(task);
        rollUp(saved.getPhase());
        support.notifyAssigned(
                project, saved.getAssignedTo(), null, TARGET, saved.getId(), saved.getName());
        return respond(saved);
    }

    @Override
    public ProjectTaskResponse updateTask(UUID projectId, UUID taskId, ProjectTaskRequest request) {
        ProjectTask task = requireTask(projectId, taskId);
        ConstructionPhase before = task.getPhase();
        UUID previousAssignee = task.getAssignedTo();
        apply(task, projectId, request);
        if (request.getStatus() != null) {
            applyStatus(task, request.getStatus());
        }
        ProjectTask saved = taskRepository.save(task);
        rollUp(saved.getPhase());
        if (!before.getId().equals(saved.getPhase().getId())) {
            rollUp(before);
        }
        support.notifyAssigned(
                saved.getPhase().getProject(),
                saved.getAssignedTo(),
                previousAssignee,
                TARGET,
                saved.getId(),
                saved.getName());
        return respond(saved);
    }

    @Override
    public ProjectTaskResponse updateStatus(
            UUID projectId, UUID taskId, ProjectTask.TaskStatus status) {
        ProjectTask task = requireTask(projectId, taskId);
        applyStatus(task, status);
        ProjectTask saved = taskRepository.save(task);
        rollUp(saved.getPhase());
        return respond(saved);
    }

    @Override
    public void deleteTask(UUID projectId, UUID taskId) {
        ProjectTask task = requireTask(projectId, taskId);
        List<ProjectTask> subtasks = taskRepository.findSubtasksByParentId(task.getId());
        Set<ConstructionPhase> phases = new LinkedHashSet<>();
        phases.add(task.getPhase());
        subtasks.forEach(s -> phases.add(s.getPhase()));
        taskRepository.deleteAll(subtasks);
        taskRepository.delete(task);
        taskRepository.flush();
        phases.forEach(this::rollUp);
    }

    private static int seq(Integer n) {
        return n == null ? 0 : n;
    }

    private static boolean open(ProjectTask t) {
        return t.getStatus() != ProjectTask.TaskStatus.COMPLETED
                && t.getStatus() != ProjectTask.TaskStatus.CANCELLED;
    }

    private ProjectTask requireTask(UUID projectId, UUID taskId) {
        accessGuard.requireProject(projectId);
        return taskRepository
                .findById(taskId)
                .filter(t -> t.getPhase().getProject().getId().equals(projectId))
                .orElseThrow(() -> new ResourceNotFoundException("Task", taskId));
    }

    /** Copies the request's fields, after checking the phase, the assignee and the main task. */
    private void apply(ProjectTask task, UUID projectId, ProjectTaskRequest request) {
        ConstructionPhase phase = support.phaseIn(projectId, request.getPhaseId(), true);
        support.checkAssignee(projectId, request.getAssignedTo(), task.getAssignedTo());
        if (request.getStartDate() != null
                && request.getDueDate() != null
                && request.getDueDate().isBefore(request.getStartDate())) {
            throw new BusinessException("The due date cannot be before the start date");
        }
        task.setParentTask(parentFor(task, projectId, request.getParentTaskId()));
        task.setPhase(phase);
        task.setName(request.getName().trim());
        task.setDescription(request.getDescription());
        if (request.getPriority() != null) {
            task.setPriority(request.getPriority());
        }
        task.setAssignedTo(request.getAssignedTo());
        task.setStartDate(request.getStartDate());
        task.setDueDate(request.getDueDate());
        task.setEstimatedHours(request.getEstimatedHours());
        task.setActualHours(request.getActualHours());
        if (request.getCompletionPercentage() != null) {
            task.setCompletionPercentage(request.getCompletionPercentage());
        }
        task.setNotes(request.getNotes());
    }

    /** One level of sub-tasks: a main task in the same project that is not itself a sub-task. */
    private ProjectTask parentFor(ProjectTask task, UUID projectId, UUID parentId) {
        if (parentId == null) {
            return null;
        }
        if (parentId.equals(task.getId())) {
            throw new BusinessException("A task cannot be part of itself");
        }
        ProjectTask parent =
                taskRepository
                        .findById(parentId)
                        .filter(p -> p.getPhase().getProject().getId().equals(projectId))
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "The main task is not in this project"));
        if (parent.getParentTask() != null) {
            throw new BusinessException("A sub-task cannot have sub-tasks of its own");
        }
        if (task.getId() != null
                && !taskRepository.findSubtasksByParentId(task.getId()).isEmpty()) {
            throw new BusinessException("A task that has sub-tasks cannot become a sub-task");
        }
        return parent;
    }

    /**
     * Completed means 100% and a completion date; starting work dates the start. Reopening a
     * completed task takes away the 100% it got from being completed (a % typed with the change
     * stays).
     */
    private static void applyStatus(ProjectTask task, ProjectTask.TaskStatus status) {
        boolean reopened =
                task.getStatus() == ProjectTask.TaskStatus.COMPLETED
                        && status != ProjectTask.TaskStatus.COMPLETED;
        if (reopened && seq(task.getCompletionPercentage()) >= 100) {
            task.setCompletionPercentage(0);
        }
        task.setStatus(status);
        if (status == ProjectTask.TaskStatus.COMPLETED) {
            task.setCompletionPercentage(100);
            if (task.getCompletedDate() == null) {
                task.setCompletedDate(PlatformTime.today());
            }
        } else {
            task.setCompletedDate(null);
            if (status == ProjectTask.TaskStatus.IN_PROGRESS && task.getStartDate() == null) {
                task.setStartDate(PlatformTime.today());
            }
        }
    }

    /**
     * A phase with tasks is as far as its tasks are on average (cancelled ones left out): at 100%
     * it is completed, with work done it is in progress, and a completed phase given new work is in
     * progress again. A phase on hold or cancelled keeps its status.
     */
    private void rollUp(ConstructionPhase phase) {
        List<ProjectTask> tasks =
                taskRepository.findByPhaseIdOrderBySequenceAsc(phase.getId()).stream()
                        .filter(t -> t.getStatus() != ProjectTask.TaskStatus.CANCELLED)
                        .toList();
        if (tasks.isEmpty()) {
            return;
        }
        int percent =
                (int)
                        Math.round(
                                tasks.stream()
                                        .mapToInt(
                                                t ->
                                                        t.getStatus()
                                                                        == ProjectTask.TaskStatus
                                                                                .COMPLETED
                                                                ? 100
                                                                : seq(t.getCompletionPercentage()))
                                        .average()
                                        .orElse(0));
        // A phase with unfinished work is never done, whatever the % typed or the rounding.
        if (percent >= 100
                && tasks.stream()
                        .anyMatch(t -> t.getStatus() != ProjectTask.TaskStatus.COMPLETED)) {
            percent = 99;
        }
        phase.setCompletionPercentage(percent);
        ConstructionPhase.PhaseStatus status = phase.getStatus();
        if (percent == 100 && status != ConstructionPhase.PhaseStatus.CANCELLED) {
            phase.setStatus(ConstructionPhase.PhaseStatus.COMPLETED);
            if (phase.getActualEndDate() == null) {
                phase.setActualEndDate(PlatformTime.today());
            }
        } else if (percent < 100 && status == ConstructionPhase.PhaseStatus.COMPLETED) {
            phase.setStatus(ConstructionPhase.PhaseStatus.IN_PROGRESS);
            phase.setActualEndDate(null);
        } else if (percent > 0 && status == ConstructionPhase.PhaseStatus.NOT_STARTED) {
            phase.setStatus(ConstructionPhase.PhaseStatus.IN_PROGRESS);
            if (phase.getStartDate() == null) {
                phase.setStartDate(PlatformTime.today());
            }
        }
        phaseRepository.save(phase);
    }

    private ProjectTaskResponse respond(ProjectTask task) {
        return respond(List.of(task)).get(0);
    }

    private List<ProjectTaskResponse> respond(List<ProjectTask> tasks) {
        Map<UUID, User> users =
                support.usersById(tasks.stream().map(ProjectTask::getAssignedTo).toList());
        LocalDate today = PlatformTime.today();
        return tasks.stream().map(t -> toResponse(t, users.get(t.getAssignedTo()), today)).toList();
    }

    static ProjectTaskResponse toResponse(ProjectTask t, User assignee, LocalDate today) {
        ProjectTask parent = t.getParentTask();
        return ProjectTaskResponse.builder()
                .id(t.getId())
                .projectId(t.getPhase().getProject().getId())
                .projectName(t.getPhase().getProject().getName())
                .phaseId(t.getPhase().getId())
                .phaseName(t.getPhase().getName())
                .name(t.getName())
                .description(t.getDescription())
                .status(t.getStatus())
                .priority(t.getPriority())
                .assignedTo(t.getAssignedTo())
                .assigneeName(ProjectTeamServiceImpl.nameOf(assignee))
                .startDate(t.getStartDate())
                .dueDate(t.getDueDate())
                .completedDate(t.getCompletedDate())
                .estimatedHours(t.getEstimatedHours())
                .actualHours(t.getActualHours())
                .completionPercentage(t.getCompletionPercentage())
                .notes(t.getNotes())
                .parentTaskId(parent != null ? parent.getId() : null)
                .parentTaskName(parent != null ? parent.getName() : null)
                .overdue(open(t) && t.getDueDate() != null && t.getDueDate().isBefore(today))
                .createdAt(t.getCreatedAt())
                .updatedAt(t.getUpdatedAt())
                .build();
    }
}
