package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.ProjectIssue;
import com.housingplatform.construction.dto.ProjectIssueRequest;
import com.housingplatform.construction.dto.ProjectIssueResponse;
import com.housingplatform.construction.repository.ProjectIssueRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.construction.service.ProjectIssueService;
import com.housingplatform.identity.domain.User;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PlatformTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectIssueServiceImpl implements ProjectIssueService {

    static final String TARGET = "ProjectIssue";

    private final ProjectIssueRepository issueRepository;
    private final ProjectWorkSupport support;
    private final ConstructionAccessGuard accessGuard;

    @Override
    @Transactional(readOnly = true)
    public List<ProjectIssueResponse> getIssues(UUID projectId) {
        accessGuard.requireProject(projectId);
        return respond(issueRepository.findByProjectIdOrderByCreatedAtDesc(projectId));
    }

    @Override
    public ProjectIssueResponse create(UUID projectId, ProjectIssueRequest request) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        ProjectIssue issue =
                ProjectIssue.builder()
                        .project(project)
                        .reportedBy(accessGuard.currentUserId())
                        .build();
        apply(issue, projectId, request);
        ProjectIssue saved = issueRepository.save(issue);
        support.notifyAssigned(
                project, saved.getAssignedTo(), null, TARGET, saved.getId(), saved.getTitle());
        return respond(List.of(saved)).get(0);
    }

    @Override
    public ProjectIssueResponse update(UUID projectId, UUID issueId, ProjectIssueRequest request) {
        ProjectIssue issue = require(projectId, issueId);
        UUID previous = issue.getAssignedTo();
        apply(issue, projectId, request);
        ProjectIssue saved = issueRepository.save(issue);
        support.notifyAssigned(
                saved.getProject(),
                saved.getAssignedTo(),
                previous,
                TARGET,
                saved.getId(),
                saved.getTitle());
        return respond(List.of(saved)).get(0);
    }

    @Override
    public void delete(UUID projectId, UUID issueId) {
        issueRepository.delete(require(projectId, issueId));
    }

    private ProjectIssue require(UUID projectId, UUID issueId) {
        accessGuard.requireProject(projectId);
        return issueRepository
                .findById(issueId)
                .filter(i -> i.getProject().getId().equals(projectId))
                .orElseThrow(() -> new ResourceNotFoundException("Issue", issueId));
    }

    private static boolean settled(ProjectIssue.IssueStatus s) {
        return s == ProjectIssue.IssueStatus.RESOLVED
                || s == ProjectIssue.IssueStatus.CLOSED
                || s == ProjectIssue.IssueStatus.CANCELLED;
    }

    /** Resolving or closing dates it; opening it again clears the date. */
    private void apply(ProjectIssue i, UUID projectId, ProjectIssueRequest r) {
        support.checkAssignee(projectId, r.getAssignedTo(), i.getAssignedTo());
        i.setPhase(support.phaseIn(projectId, r.getPhaseId(), false));
        i.setTitle(r.getTitle().trim());
        i.setDescription(r.getDescription().trim());
        if (r.getType() != null) i.setType(r.getType());
        if (r.getSeverity() != null) i.setSeverity(r.getSeverity());
        if (r.getPriority() != null) i.setPriority(r.getPriority());
        if (r.getStatus() != null) i.setStatus(r.getStatus());
        i.setAssignedTo(r.getAssignedTo());
        i.setDueDate(r.getDueDate());
        i.setResolution(r.getResolution());
        i.setImpact(r.getImpact());
        i.setMitigationPlan(r.getMitigationPlan());
        boolean resolved =
                i.getStatus() == ProjectIssue.IssueStatus.RESOLVED
                        || i.getStatus() == ProjectIssue.IssueStatus.CLOSED;
        if (!resolved) {
            i.setResolvedDate(null);
        } else if (i.getResolvedDate() == null) {
            i.setResolvedDate(PlatformTime.today());
        }
    }

    private List<ProjectIssueResponse> respond(List<ProjectIssue> issues) {
        Map<UUID, User> users =
                support.usersById(
                        issues.stream()
                                .flatMap(i -> Stream.of(i.getReportedBy(), i.getAssignedTo()))
                                .toList());
        LocalDate today = PlatformTime.today();
        return issues.stream()
                .map(
                        i ->
                                ProjectIssueResponse.builder()
                                        .id(i.getId())
                                        .projectId(i.getProject().getId())
                                        .phaseId(i.getPhase() != null ? i.getPhase().getId() : null)
                                        .phaseName(
                                                i.getPhase() != null
                                                        ? i.getPhase().getName()
                                                        : null)
                                        .title(i.getTitle())
                                        .description(i.getDescription())
                                        .type(i.getType())
                                        .severity(i.getSeverity())
                                        .status(i.getStatus())
                                        .priority(i.getPriority())
                                        .reportedBy(i.getReportedBy())
                                        .reporterName(
                                                ProjectTeamServiceImpl.nameOf(
                                                        users.get(i.getReportedBy())))
                                        .assignedTo(i.getAssignedTo())
                                        .assigneeName(
                                                ProjectTeamServiceImpl.nameOf(
                                                        users.get(i.getAssignedTo())))
                                        .dueDate(i.getDueDate())
                                        .resolvedDate(i.getResolvedDate())
                                        .resolution(i.getResolution())
                                        .impact(i.getImpact())
                                        .mitigationPlan(i.getMitigationPlan())
                                        .overdue(
                                                !settled(i.getStatus())
                                                        && i.getDueDate() != null
                                                        && i.getDueDate().isBefore(today))
                                        .createdAt(i.getCreatedAt())
                                        .build())
                .toList();
    }
}
