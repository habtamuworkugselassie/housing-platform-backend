package com.housingplatform.construction.service;

import com.housingplatform.construction.dto.ProjectTeamMemberRequest;
import com.housingplatform.construction.dto.ProjectTeamMemberResponse;
import com.housingplatform.construction.dto.TeamCandidate;
import java.util.List;
import java.util.UUID;

/**
 * A construction project's team: people of the project's own company. Team members can open the
 * project ({@link ConstructionAccessGuard}) and be given its tasks.
 */
public interface ProjectTeamService {

    List<ProjectTeamMemberResponse> getTeam(UUID projectId);

    /** Active people of the project's company who are not on the team yet. */
    List<TeamCandidate> getCandidates(UUID projectId);

    ProjectTeamMemberResponse addMember(UUID projectId, ProjectTeamMemberRequest request);

    ProjectTeamMemberResponse changeRole(
            UUID projectId, UUID memberId, ProjectTeamMemberRequest request);

    /** Takes the person off the team; their unfinished tasks become unassigned. */
    void removeMember(UUID projectId, UUID memberId);
}
