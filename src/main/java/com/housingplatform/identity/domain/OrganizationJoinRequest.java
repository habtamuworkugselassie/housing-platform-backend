package com.housingplatform.identity.domain;

import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A signed-in user asking to join an existing approved company. While it is {@link Status#PENDING}
 * the applicant is linked to the company for reading only; the company's own admin approves it
 * (activating full membership) or rejects it. Every decision is kept.
 */
@Entity
@Table(name = "organization_join_requests")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class OrganizationJoinRequest extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "requested_role", nullable = false, length = 20)
    private User.UserRole requestedRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.PENDING;

    @Column(name = "decided_by_user_id")
    private UUID decidedByUserId;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_note", columnDefinition = "TEXT")
    private String decisionNote;

    public enum Status {
        PENDING,
        APPROVED,
        REJECTED,
        WITHDRAWN
    }

    public UUID getUserId() {
        return user != null ? user.getId() : null;
    }

    public UUID getOrganizationId() {
        return organization != null ? organization.getId() : null;
    }
}
