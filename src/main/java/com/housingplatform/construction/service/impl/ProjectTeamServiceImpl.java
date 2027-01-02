package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.ProjectTask;
import com.housingplatform.construction.domain.ProjectTeamMember;
import com.housingplatform.construction.dto.ProjectTeamMemberRequest;
import com.housingplatform.construction.dto.ProjectTeamMemberResponse;
import com.housingplatform.construction.dto.TeamCandidate;
import com.housingplatform.construction.repository.ProjectTaskRepository;
import com.housingplatform.construction.repository.ProjectTeamMemberRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.construction.service.ProjectTeamService;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PlatformTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectTeamServiceImpl implements ProjectTeamService {

    private final ProjectTeamMemberRepository teamRepository;
    private final ProjectTaskRepository taskRepository;
    private final UserRepository userRepository;
    private final ConstructionAccessGuard accessGuard;

    /** "First Last", or the email when the account has no name. */
    static String nameOf(User user) {
        if (user == null) {
            return null;
        }
        String name =
                ((user.getFirstName() == null ? "" : user.getFirstName())
                                + " "
                                + (user.getLastName() == null ? "" : user.getLastName()))
                        .trim();
        return name.isEmpty() ? user.getEmail() : name;
    }

    private static boolean usable(User user) {
        return user.getStatus() == User.UserStatus.ACTIVE
                || user.getStatus() == User.UserStatus.PENDING_VERIFICATION;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectTeamMemberResponse> getTeam(UUID projectId) {
        accessGuard.requireProject(projectId);
        List<ProjectTeamMember> members = teamRepository.findActiveMembersByProjectId(projectId);
        Map<UUID, User> users =
                userRepository
                        .findAllById(members.stream().map(ProjectTeamMember::getUserId).toList())
                        .stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));
        return members.stream().map(m -> toResponse(m, users.get(m.getUserId()))).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeamCandidate> getCandidates(UUID projectId) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        if (project.getRealEstateCompanyId() == null) {
            return List.of();
        }
        Set<UUID> onTeam =
                teamRepository.findActiveMembersByProjectId(projectId).stream()
                        .map(ProjectTeamMember::getUserId)
                        .collect(Collectors.toSet());
        return userRepository.findByOrganizationId(project.getRealEstateCompanyId()).stream()
                .filter(u -> usable(u) && !onTeam.contains(u.getId()))
                .map(u -> new TeamCandidate(u.getId(), nameOf(u), u.getEmail()))
                .toList();
    }

    @Override
    public ProjectTeamMemberResponse addMember(UUID projectId, ProjectTeamMemberRequest request) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        User user =
                userRepository
                        .findById(request.getUserId())
                        .filter(
                                u ->
                                        usable(u)
                                                && u.getOrganization() != null
                                                && u.getOrganization()
                                                        .getId()
                                                        .equals(project.getRealEstateCompanyId()))
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "Only people of the project's own company can join its team"));
        // A person taken off the team earlier keeps their row (one per project): it comes back.
        ProjectTeamMember member =
                teamRepository
                        .findByProjectIdAndUserId(projectId, user.getId())
                        .orElseGet(
                                () ->
                                        ProjectTeamMember.builder()
                                                .project(project)
                                                .userId(user.getId())
                                                .build());
        if (member.getId() != null && member.getStatus() == ProjectTeamMember.MemberStatus.ACTIVE) {
            throw new BusinessException("This person is already on the team");
        }
        member.setStatus(ProjectTeamMember.MemberStatus.ACTIVE);
        member.setAssignedDate(PlatformTime.today());
        if (request.getRole() != null) {
            member.setRole(request.getRole());
        }
        member.setNotes(request.getNotes());
        return toResponse(teamRepository.save(member), user);
    }

    @Override
    public ProjectTeamMemberResponse changeRole(
            UUID projectId, UUID memberId, ProjectTeamMemberRequest request) {
        ProjectTeamMember member = requireMember(projectId, memberId);
        if (request.getRole() != null) {
            member.setRole(request.getRole());
        }
        member.setNotes(request.getNotes());
        return toResponse(
                teamRepository.save(member),
                userRepository.findById(member.getUserId()).orElse(null));
    }

    @Override
    public void removeMember(UUID projectId, UUID memberId) {
        ProjectTeamMember member = requireMember(projectId, memberId);
        member.setStatus(ProjectTeamMember.MemberStatus.REMOVED);
        teamRepository.save(member);
        for (ProjectTask task : taskRepository.findByProjectId(projectId)) {
            if (member.getUserId().equals(task.getAssignedTo())
                    && task.getStatus() != ProjectTask.TaskStatus.COMPLETED
                    && task.getStatus() != ProjectTask.TaskStatus.CANCELLED) {
                task.setAssignedTo(null);
            }
        }
    }

    private ProjectTeamMember requireMember(UUID projectId, UUID memberId) {
        accessGuard.requireProject(projectId);
        return teamRepository
                .findById(memberId)
                .filter(
                        m ->
                                m.getProject().getId().equals(projectId)
                                        && m.getStatus() == ProjectTeamMember.MemberStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Team member", memberId));
    }

    private static ProjectTeamMemberResponse toResponse(ProjectTeamMember m, User user) {
        return ProjectTeamMemberResponse.builder()
                .id(m.getId())
                .projectId(m.getProject().getId())
                .userId(m.getUserId())
                .name(nameOf(user))
                .email(user != null ? user.getEmail() : null)
                .role(m.getRole())
                .assignedDate(m.getAssignedDate())
                .notes(m.getNotes())
                .build();
    }
}
