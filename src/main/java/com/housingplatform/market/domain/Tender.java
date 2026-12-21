package com.housingplatform.market.domain;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A call for bids published by a real-estate developer. Bids stay sealed until {@link #openingAt}.
 */
@Entity
@Table(name = "tenders")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class Tender extends BaseAuditEntity {

    public enum Status {
        DRAFT,
        OPEN,
        /** Submission deadline passed; bids still sealed until opening. */
        CLOSED,
        /** Opened: the developer can read and score bids. */
        UNDER_EVALUATION,
        AWARDED,
        CANCELLED
    }

    public enum Visibility {
        PUBLIC,
        INVITED
    }

    public enum EvaluationMethod {
        LOWEST_PRICE,
        WEIGHTED
    }

    @Column(nullable = false, unique = true, length = 30)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "developer_org_id")
    private Organization developer;

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private MarketCategory category;

    @Column(nullable = false)
    private String title;

    @Column(name = "scope_en", columnDefinition = "TEXT")
    private String scopeEn;

    @Column(name = "scope_am", columnDefinition = "TEXT")
    private String scopeAm;

    @Column(name = "site_location")
    private String siteLocation;

    @Column(length = 120)
    private String region;

    private Double latitude;
    private Double longitude;

    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "budget_min", precision = 19, scale = 2)
    private BigDecimal budgetMin;

    @Column(name = "budget_max", precision = 19, scale = 2)
    private BigDecimal budgetMax;

    @Column(nullable = false, length = 10)
    @Builder.Default
    private String currency = "ETB";

    @Column(name = "budget_visible", nullable = false)
    @Builder.Default
    private boolean budgetVisible = false;

    /**
     * Sample data, there to show how tenders look. It behaves like any tender on screen, but it
     * never sends an email: the companies it would reach are real.
     */
    @Column(nullable = false)
    @Builder.Default
    private boolean sample = false;

    /** Comma-separated {@link Organization.OrganizationType} names. */
    @Column(name = "eligible_org_types", nullable = false, length = 500)
    @Builder.Default
    private String eligibleOrgTypes = "CONTRACTOR";

    @Enumerated(EnumType.STRING)
    @Column(name = "min_verification", nullable = false, length = 10)
    @Builder.Default
    private Organization.VerificationLevel minVerification = Organization.VerificationLevel.HALF;

    @Column(name = "required_documents", length = 1000)
    private String requiredDocuments;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Visibility visibility = Visibility.PUBLIC;

    @Enumerated(EnumType.STRING)
    @Column(name = "evaluation_method", nullable = false, length = 20)
    @Builder.Default
    private EvaluationMethod evaluationMethod = EvaluationMethod.LOWEST_PRICE;

    @Column(name = "weight_price", nullable = false)
    @Builder.Default
    private int weightPrice = 100;

    @Column(name = "weight_experience", nullable = false)
    @Builder.Default
    private int weightExperience = 0;

    @Column(name = "weight_duration", nullable = false)
    @Builder.Default
    private int weightDuration = 0;

    @Column(name = "weight_quality", nullable = false)
    @Builder.Default
    private int weightQuality = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.DRAFT;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "questions_deadline")
    private LocalDateTime questionsDeadline;

    @Column(name = "submission_deadline")
    private LocalDateTime submissionDeadline;

    @Column(name = "opening_at")
    private LocalDateTime openingAt;

    @Column(name = "expected_award_at")
    private LocalDate expectedAwardAt;

    @Column(name = "opened_at")
    private LocalDateTime openedAt;

    @Column(name = "awarded_at")
    private LocalDateTime awardedAt;

    @Column(name = "awarded_bid_id")
    private UUID awardedBidId;

    @Column(name = "award_reason", columnDefinition = "TEXT")
    private String awardReason;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "reminder_sent", nullable = false)
    @Builder.Default
    private boolean reminderSent = false;

    @Column(name = "view_count", nullable = false)
    @Builder.Default
    private long viewCount = 0;

    @OneToMany(mappedBy = "tender", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("displayOrder ASC")
    @Builder.Default
    private List<MediaAttachment> documents = new ArrayList<>();

    @OneToMany(mappedBy = "tender", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    @Builder.Default
    private List<TenderHistory> history = new ArrayList<>();

    public List<Organization.OrganizationType> eligibleTypes() {
        List<Organization.OrganizationType> out = new ArrayList<>();
        if (eligibleOrgTypes == null) return out;
        for (String s : eligibleOrgTypes.split(",")) {
            String t = s.trim();
            if (t.isEmpty()) continue;
            try {
                out.add(Organization.OrganizationType.valueOf(t));
            } catch (IllegalArgumentException ignored) {
                // unknown type in csv: skip
            }
        }
        return out;
    }

    public void setEligibleTypes(List<Organization.OrganizationType> types) {
        eligibleOrgTypes =
                types == null || types.isEmpty()
                        ? "CONTRACTOR"
                        : String.join(",", types.stream().map(Enum::name).toList());
    }

    public List<String> requiredDocumentList() {
        return requiredDocuments == null || requiredDocuments.isBlank()
                ? List.of()
                : Arrays.stream(requiredDocuments.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();
    }

    /** True once bid amounts may be read. */
    public boolean isOpened() {
        return openedAt != null;
    }

    public boolean acceptsBids() {
        return status == Status.OPEN
                && (submissionDeadline == null || LocalDateTime.now().isBefore(submissionDeadline));
    }

    public boolean isListed() {
        return visibility == Visibility.PUBLIC
                && status != Status.DRAFT
                && status != Status.CANCELLED;
    }
}
