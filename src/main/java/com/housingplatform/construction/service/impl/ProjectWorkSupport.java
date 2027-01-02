package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionPhase;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.ProjectTeamMember;
import com.housingplatform.construction.dto.ConstructionAssignmentEvent;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.repository.ProjectTeamMemberRepository;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.security.UserContext;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** What the tasks, milestones, issues and documents of a project share. */
@Component
@RequiredArgsConstructor
class ProjectWorkSupport {

    private final ConstructionPhaseRepository phaseRepository;
    private final ProjectTeamMemberRepository teamRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;

    /** The phase, which must be in the project; null for no phase when it is optional. */
    ConstructionPhase phaseIn(UUID projectId, UUID phaseId, boolean required) {
        if (phaseId == null) {
            if (required) {
                throw new BusinessException("Choose a phase");
            }
            return null;
        }
        return phaseRepository
                .findById(phaseId)
                .filter(p -> p.getProject().getId().equals(projectId))
                .orElseThrow(() -> new BusinessException("The phase is not in this project"));
    }

    /**
     * Work is given only to an active member of the project's team. An unchanged assignee stays,
     * even one who has left the team since (finished work keeps who did it).
     */
    void checkAssignee(UUID projectId, UUID assignee, UUID current) {
        if (assignee != null
                && !assignee.equals(current)
                && teamRepository
                        .findByProjectIdAndUserId(projectId, assignee)
                        .filter(m -> m.getStatus() == ProjectTeamMember.MemberStatus.ACTIVE)
                        .isEmpty()) {
            throw new BusinessException("Work can only be given to a member of the project's team");
        }
    }

    Map<UUID, User> usersById(Collection<UUID> ids) {
        return userRepository
                .findAllById(ids.stream().filter(Objects::nonNull).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    String nameOf(UUID userId) {
        return userId == null
                ? null
                : ProjectTeamServiceImpl.nameOf(userRepository.findById(userId).orElse(null));
    }

    /** Tells the new assignee, unless they gave it to themselves or nothing changed. */
    void notifyAssigned(
            ConstructionProject project,
            UUID assignee,
            UUID previous,
            String targetType,
            UUID targetId,
            String title) {
        UUID actor = UserContext.getCurrentUserIdOrNull();
        if (assignee == null || assignee.equals(previous) || assignee.equals(actor)) {
            return;
        }
        events.publishEvent(
                new ConstructionAssignmentEvent(
                        assignee,
                        actor,
                        project.getId(),
                        project.getName(),
                        targetType,
                        targetId,
                        title));
    }
}
