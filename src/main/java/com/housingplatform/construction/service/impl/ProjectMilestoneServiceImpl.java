package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.ProjectMilestone;
import com.housingplatform.construction.dto.ProjectMilestoneRequest;
import com.housingplatform.construction.dto.ProjectMilestoneResponse;
import com.housingplatform.construction.repository.ProjectMilestoneRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.construction.service.ProjectMilestoneService;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PlatformTime;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectMilestoneServiceImpl implements ProjectMilestoneService {

    private final ProjectMilestoneRepository milestoneRepository;
    private final ProjectWorkSupport support;
    private final ConstructionAccessGuard accessGuard;

    @Override
    @Transactional(readOnly = true)
    public List<ProjectMilestoneResponse> getMilestones(UUID projectId) {
        accessGuard.requireProject(projectId);
        LocalDate today = PlatformTime.today();
        return milestoneRepository.findByProjectIdOrderByTargetDateAsc(projectId).stream()
                .map(m -> toResponse(m, today))
                .toList();
    }

    @Override
    public ProjectMilestoneResponse create(UUID projectId, ProjectMilestoneRequest request) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        ProjectMilestone m = ProjectMilestone.builder().project(project).build();
        apply(m, projectId, request);
        return toResponse(milestoneRepository.save(m), PlatformTime.today());
    }

    @Override
    public ProjectMilestoneResponse update(
            UUID projectId, UUID milestoneId, ProjectMilestoneRequest request) {
        ProjectMilestone m = require(projectId, milestoneId);
        apply(m, projectId, request);
        return toResponse(milestoneRepository.save(m), PlatformTime.today());
    }

    @Override
    public void delete(UUID projectId, UUID milestoneId) {
        milestoneRepository.delete(require(projectId, milestoneId));
    }

    private ProjectMilestone require(UUID projectId, UUID milestoneId) {
        accessGuard.requireProject(projectId);
        return milestoneRepository
                .findById(milestoneId)
                .filter(m -> m.getProject().getId().equals(projectId))
                .orElseThrow(() -> new ResourceNotFoundException("Milestone", milestoneId));
    }

    /** Achieved means 100% and, unless given, today as the date it was reached. */
    private void apply(ProjectMilestone m, UUID projectId, ProjectMilestoneRequest r) {
        m.setPhase(support.phaseIn(projectId, r.getPhaseId(), false));
        m.setName(r.getName().trim());
        m.setDescription(r.getDescription());
        m.setTargetDate(r.getTargetDate());
        m.setActualDate(r.getActualDate());
        if (r.getStatus() != null) {
            m.setStatus(r.getStatus());
        }
        if (r.getCritical() != null) {
            m.setIsCritical(r.getCritical());
        }
        if (r.getCompletionPercentage() != null) {
            m.setCompletionPercentage(r.getCompletionPercentage());
        }
        m.setNotes(r.getNotes());
        if (m.getStatus() == ProjectMilestone.MilestoneStatus.ACHIEVED) {
            m.setCompletionPercentage(100);
            if (m.getActualDate() == null) {
                m.setActualDate(PlatformTime.today());
            }
        }
    }

    static ProjectMilestoneResponse toResponse(ProjectMilestone m, LocalDate today) {
        boolean done =
                m.getStatus() == ProjectMilestone.MilestoneStatus.ACHIEVED
                        || m.getStatus() == ProjectMilestone.MilestoneStatus.CANCELLED;
        return ProjectMilestoneResponse.builder()
                .id(m.getId())
                .projectId(m.getProject().getId())
                .phaseId(m.getPhase() != null ? m.getPhase().getId() : null)
                .phaseName(m.getPhase() != null ? m.getPhase().getName() : null)
                .name(m.getName())
                .description(m.getDescription())
                .targetDate(m.getTargetDate())
                .actualDate(m.getActualDate())
                .status(m.getStatus())
                .critical(Boolean.TRUE.equals(m.getIsCritical()))
                .completionPercentage(m.getCompletionPercentage())
                .notes(m.getNotes())
                .overdue(!done && m.getTargetDate() != null && m.getTargetDate().isBefore(today))
                .build();
    }
}
