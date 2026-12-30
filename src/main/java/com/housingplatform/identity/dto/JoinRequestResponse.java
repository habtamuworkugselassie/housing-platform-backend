package com.housingplatform.identity.dto;

import com.housingplatform.identity.domain.OrganizationJoinRequest;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

/** A company join request as the applicant and the company's admin see it. */
@Data
@Builder
public class JoinRequestResponse {
    private UUID id;
    private UUID organizationId;
    private String organizationName;
    private UUID userId;
    private String applicantName;
    private String applicantEmail;
    private String requestedRole;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime decidedAt;
    private String decisionNote;

    public static JoinRequestResponse from(OrganizationJoinRequest r) {
        var user = r.getUser();
        var org = r.getOrganization();
        String name =
                user == null
                        ? null
                        : ((user.getFirstName() == null ? "" : user.getFirstName())
                                        + " "
                                        + (user.getLastName() == null ? "" : user.getLastName()))
                                .trim();
        return JoinRequestResponse.builder()
                .id(r.getId())
                .organizationId(org == null ? null : org.getId())
                .organizationName(org == null ? null : org.getName())
                .userId(user == null ? null : user.getId())
                .applicantName(
                        name == null || name.isBlank()
                                ? (user == null ? null : user.getEmail())
                                : name)
                .applicantEmail(user == null ? null : user.getEmail())
                .requestedRole(r.getRequestedRole() == null ? null : r.getRequestedRole().name())
                .status(r.getStatus() == null ? null : r.getStatus().name())
                .createdAt(r.getCreatedAt())
                .decidedAt(r.getDecidedAt())
                .decisionNote(r.getDecisionNote())
                .build();
    }
}
