package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectTeamMember;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import lombok.Data;

/** Adds a colleague to a project's team, or changes their role (userId is then ignored). */
@Data
public class ProjectTeamMemberRequest {

    @NotNull(message = "Choose a person")
    private UUID userId;

    private ProjectTeamMember.TeamRole role;

    private String notes;
}
