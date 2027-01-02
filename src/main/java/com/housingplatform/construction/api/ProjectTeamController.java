package com.housingplatform.construction.api;

import com.housingplatform.construction.dto.ProjectTeamMemberRequest;
import com.housingplatform.construction.dto.ProjectTeamMemberResponse;
import com.housingplatform.construction.dto.TeamCandidate;
import com.housingplatform.construction.service.ProjectTeamService;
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
@RequestMapping("/api/v1/construction-projects/{projectId}/team")
@Tag(name = "Construction Project Team", description = "The people working on a project")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class ProjectTeamController {

    private final ProjectTeamService teamService;

    @GetMapping
    @Operation(summary = "The project's team")
    public List<ProjectTeamMemberResponse> getTeam(@PathVariable UUID projectId) {
        return teamService.getTeam(projectId);
    }

    @GetMapping("/candidates")
    @Operation(summary = "People of the project's company who can join its team")
    public List<TeamCandidate> getCandidates(@PathVariable UUID projectId) {
        return teamService.getCandidates(projectId);
    }

    @PostMapping
    @Operation(summary = "Add a person to the team")
    public ResponseEntity<ProjectTeamMemberResponse> addMember(
            @PathVariable UUID projectId, @Valid @RequestBody ProjectTeamMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(teamService.addMember(projectId, request));
    }

    @PutMapping("/{memberId}")
    @Operation(summary = "Change a team member's role or note")
    public ProjectTeamMemberResponse changeRole(
            @PathVariable UUID projectId,
            @PathVariable UUID memberId,
            @RequestBody ProjectTeamMemberRequest request) {
        return teamService.changeRole(projectId, memberId, request);
    }

    @DeleteMapping("/{memberId}")
    @Operation(summary = "Take a person off the team; their unfinished tasks become unassigned")
    public ResponseEntity<Void> removeMember(
            @PathVariable UUID projectId, @PathVariable UUID memberId) {
        teamService.removeMember(projectId, memberId);
        return ResponseEntity.noContent().build();
    }
}
