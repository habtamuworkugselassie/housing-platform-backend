package com.housingplatform.identity.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * A request to change the TIN of a company whose TIN is already relied on. The active TIN stays
 * until an admin approves. The row is its own audit trail: who asked, what eTrade answered then,
 * who decided and why. What was asked is never rewritten.
 */
@Entity
@Table(name = "organization_tin_changes")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class OrganizationTinChange extends BaseEntity {

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** The TIN in force when the request was made. */
    @Column(name = "current_tin", updatable = false)
    private String currentTin;

    @Column(name = "requested_tin", nullable = false, length = 20, updatable = false)
    private String requestedTin;

    @Column(columnDefinition = "TEXT", updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(name = "etrade_outcome", nullable = false, length = 20)
    private EtradeOutcome etradeOutcome;

    @Column(name = "etrade_business_name", length = 500)
    private String etradeBusinessName;

    /** Whether the name on eTrade is the company's; null when nothing came back. */
    @Column(name = "etrade_name_matches")
    private Boolean etradeNameMatches;

    @Column(name = "etrade_license_active")
    private Boolean etradeLicenseActive;

    /** The record eTrade returned for the requested TIN, as JSON, kept as it was. */
    @Column(name = "etrade_snapshot", columnDefinition = "TEXT")
    private String etradeSnapshot;

    @Column(name = "etrade_checked_at")
    private LocalDateTime etradeCheckedAt;

    /** Another company of ours already holds the requested TIN. */
    @Column(name = "tin_used_by_other", nullable = false)
    private boolean tinUsedByOther;

    /** The certificate of the old TIN, set aside when the change was approved. */
    @Column(name = "previous_tin_document", length = 1000)
    private String previousTinDocument;

    @Column(name = "requested_by_user_id", updatable = false)
    private UUID requestedByUserId;

    @Column(name = "reviewed_by_user_id")
    private UUID reviewedByUserId;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_note", columnDefinition = "TEXT")
    private String reviewNote;

    public enum Status {
        PENDING,
        APPROVED,
        REJECTED,
        CANCELLED
    }

    /** What the lookup gave: a record, no record under the TIN, or no answer at all. */
    public enum EtradeOutcome {
        FOUND,
        NOT_FOUND,
        UNAVAILABLE
    }
}
