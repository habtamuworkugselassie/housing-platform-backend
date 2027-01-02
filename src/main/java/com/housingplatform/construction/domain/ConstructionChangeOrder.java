package com.housingplatform.construction.domain;

import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A change to a project's scope (a variation) with what it adds to the cost and the time. It is
 * proposed, then approved or rejected by someone other than who asked; approved ones revise the
 * budget and the end date without changing the originals.
 */
@Entity
@Table(
        name = "construction_change_orders",
        uniqueConstraints = {@UniqueConstraint(columnNames = {"project_id", "number"})})
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class ConstructionChangeOrder extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private ConstructionProject project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "phase_id")
    private ConstructionPhase phase;

    /** 1, 2, 3... within the project. */
    @Column(nullable = false)
    private Integer number;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private Reason reason;

    /** What it adds to the cost; negative when it saves money. */
    @Column(name = "cost_impact", precision = 19, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal costImpact = BigDecimal.ZERO;

    /** Days it adds to the end date; negative when it saves time. */
    @Column(name = "time_impact_days", nullable = false)
    @Builder.Default
    private Integer timeImpactDays = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.PROPOSED;

    @Column(name = "requested_by")
    private UUID requestedBy;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_note", columnDefinition = "TEXT")
    private String decisionNote;

    public enum Status {
        PROPOSED,
        APPROVED,
        REJECTED,
        CANCELLED
    }

    public enum Reason {
        CLIENT_REQUEST,
        DESIGN_CHANGE,
        SITE_CONDITION,
        REGULATION,
        ERROR_OR_OMISSION,
        PRICE_CHANGE,
        OTHER
    }
}
