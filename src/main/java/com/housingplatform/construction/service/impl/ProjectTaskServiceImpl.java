package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionPhase;
import com.housingplatform.construction.domain.ProjectTask;
import com.housingplatform.construction.domain.ProjectTeamMember;
import com.housingplatform.construction.dto.ProjectTaskChoices;
import com.housingplatform.construction.dto.ProjectTaskRequest;
import com.housingplatform.construction.dto.ProjectTaskResponse;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.repository.ProjectTaskRepository;
import com.housingplatform.construction.repository.ProjectTeamMemberRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.construction.service.ProjectTaskService;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PlatformTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectTaskServiceImpl implements ProjectTaskService {

    private final ProjectTaskRepository taskRepository;
    private final ConstructionPhaseRepository phaseRepository;
    private final ProjectTeamMemberRepository teamRepository;
    private final UserRepository userRepository;
    private final ConstructionAccessGuard accessGuard;

    @Override
    @Transactional(readOnly = true)
    public List<ProjectTaskResponse> getTasks(UUID projectId) {
        accessGuard.requireProject(projectId);
        List<ProjectTask> tasks = taskRepository.findByProjectId(projectId);
        Map<UUID, User> users =
                userRepository
                        .findAllById(
                                tasks.stream()
                                        .map(ProjectTask::getAssignedTo)
                                        .filter(Objects::nonNull)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));
        LocalDate today = PlatformTime.today();
        return tasks.stream()
                .sorted(
                        Comparator.comparing((ProjectTask t) -> seq(t.getPhase().getSequence()))
                                .thenComparing(t -> seq(t.getSequence()))
                                .thenComparing(
                                        ProjectTask::getCreatedAt,
                                        Comparator.nullsLast(LocalDateTime::compareTo)))
                .map(t -> toResponse(t, users.get(t.getAssignedTo()), today))
                .toList();
    }

    @Override
    public ProjectTaskResponse createTask(UUID projectId, ProjectTaskRequest request) {
        accessGuard.requireProject(projectId);
        ProjectTask task = ProjectTask.builder().build();
        apply(task, projectId, request);
        applyStatus(
                task,
                request.getStatus() != null ? request.getStatus() : ProjectTask.TaskStatus.TODO);
        return respond(taskRepository.save(task));
    }

    @Override
    public ProjectTaskResponse updateTask(UUID projectId, UUID taskId, ProjectTaskRequest request) {
        ProjectTask task = requireTask(projectId, taskId);
        apply(task, projectId, request);
        if (request.getStatus() != null) {
            applyStatus(task, request.getStatus());
        }
        return respond(taskRepository.save(task));
    }

    @Override
    public ProjectTaskResponse updateStatus(
            UUID projectId, UUID taskId, ProjectTask.TaskStatus status) {
        ProjectTask task = requireTask(projectId, taskId);
        applyStatus(task, status);
        return respond(taskRepository.save(task));
    }

    @Override
    public void deleteTask(UUID projectId, UUID taskId) {
        taskRepository.delete(requireTask(projectId, taskId));
    }

    @Override
    public ProjectTaskChoices choices() {
        return new ProjectTaskChoices(
                names(ProjectTask.TaskStatus.values()),
                names(ProjectTask.TaskPriority.values()),
                names(ProjectTeamMember.TeamRole.values()));
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    private static int seq(Integer sequence) {
        return sequence == null ? 0 : sequence;
    }

    private ProjectTask requireTask(UUID projectId, UUID taskId) {
        accessGuard.requireProject(projectId);
        return taskRepository
                .findById(taskId)
                .filter(t -> t.getPhase().getProject().getId().equals(projectId))
                .orElseThrow(() -> new ResourceNotFoundException("Task", taskId));
    }

    /** Copies the request's fields, after checking the phase and the assignee belong here. */
    private void apply(ProjectTask task, UUID projectId, ProjectTaskRequest request) {
        ConstructionPhase phase =
                phaseRepository
                        .findById(request.getPhaseId())
                        .filter(p -> p.getProject().getId().equals(projectId))
                        .orElseThrow(
                                () -> new BusinessException("The phase is not in this project"));
        // An unchanged assignee stays, even one who has left the team since (a finished task).
        if (request.getAssignedTo() != null
                && !request.getAssignedTo().equals(task.getAssignedTo())
                && teamRepository
                        .findByProjectIdAndUserId(projectId, request.getAssignedTo())
                        .filter(m -> m.getStatus() == ProjectTeamMember.MemberStatus.ACTIVE)
                        .isEmpty()) {
            throw new BusinessException(
                    "A task can only be given to a member of the project's team");
        }
        if (request.getStartDate() != null
                && request.getDueDate() != null
                && request.getDueDate().isBefore(request.getStartDate())) {
            throw new BusinessException("The due date cannot be before the start date");
        }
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

    /** Completed means 100% and a completion date; starting work dates the start. */
    private static void applyStatus(ProjectTask task, ProjectTask.TaskStatus status) {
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

    private ProjectTaskResponse respond(ProjectTask task) {
        User assignee =
                task.getAssignedTo() == null
                        ? null
                        : userRepository.findById(task.getAssignedTo()).orElse(null);
        return toResponse(task, assignee, PlatformTime.today());
    }

    static ProjectTaskResponse toResponse(ProjectTask t, User assignee, LocalDate today) {
        boolean open =
                t.getStatus() != ProjectTask.TaskStatus.COMPLETED
                        && t.getStatus() != ProjectTask.TaskStatus.CANCELLED;
        return ProjectTaskResponse.builder()
                .id(t.getId())
                .projectId(t.getPhase().getProject().getId())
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
                .overdue(open && t.getDueDate() != null && t.getDueDate().isBefore(today))
                .createdAt(t.getCreatedAt())
                .updatedAt(t.getUpdatedAt())
                .build();
    }
}
