package com.housingplatform.market.domain;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** One organization's bid on a tender; resubmission bumps the version and keeps the old one. */
@Entity
@Table(name = "tender_bids")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class TenderBid extends BaseAuditEntity {

    public enum Status {
        DRAFT,
        SUBMITTED,
        WITHDRAWN,
        SHORTLISTED,
        REJECTED,
        AWARDED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tender_id")
    private Tender tender;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bidder_org_id")
    private Organization bidder;

    @Column(name = "submitted_by_user_id")
    private UUID submittedByUserId;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "version_no", nullable = false)
    @Builder.Default
    private int versionNo = 0;

    @Column(name = "total_amount", precision = 19, scale = 2)
    private BigDecimal totalAmount;

    @Column(nullable = false, length = 10)
    @Builder.Default
    private String currency = "ETB";

    @Column(name = "vat_inclusive", nullable = false)
    @Builder.Default
    private boolean vatInclusive = true;

    @Column(name = "duration_days")
    private Integer durationDays;

    @Column(name = "start_available_from")
    private LocalDate startAvailableFrom;

    @Column(name = "validity_days")
    private Integer validityDays;

    @Column(columnDefinition = "TEXT")
    private String methodology;

    @Column(columnDefinition = "TEXT")
    private String team;

    @Column(name = "references_text", columnDefinition = "TEXT")
    private String referencesText;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.DRAFT;

    @Column(name = "score_price", precision = 6, scale = 2)
    private BigDecimal scorePrice;

    @Column(name = "score_experience", precision = 6, scale = 2)
    private BigDecimal scoreExperience;

    @Column(name = "score_duration", precision = 6, scale = 2)
    private BigDecimal scoreDuration;

    @Column(name = "score_quality", precision = 6, scale = 2)
    private BigDecimal scoreQuality;

    @Column(name = "score_total", precision = 6, scale = 2)
    private BigDecimal scoreTotal;

    @Column(name = "evaluator_notes", columnDefinition = "TEXT")
    private String evaluatorNotes;

    @Column(name = "withdrawn_at")
    private LocalDateTime withdrawnAt;

    @OneToMany(mappedBy = "bid", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<TenderBidItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "bid", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("versionNo ASC")
    @Builder.Default
    private List<TenderBidVersion> versions = new ArrayList<>();

    /** A bid that counts: submitted and not withdrawn. */
    public boolean isLive() {
        return status != Status.DRAFT && status != Status.WITHDRAWN;
    }
}
