package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectTeamMember;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ProjectTeamMemberResponse {
    private UUID id;
    private UUID projectId;
    private UUID userId;
    private String name;
    private String email;
    private ProjectTeamMember.TeamRole role;
    private LocalDate assignedDate;
    private String notes;
}
