package com.housingplatform.market.dto;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;
import com.housingplatform.market.domain.TenderInvitation;
import com.housingplatform.market.dto.MarketDtos.SellerSummary;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

/** Tenders, invitations, bids, questions. */
public final class TenderDtos {
    private TenderDtos() {}

    @Data
    public static class TenderRequest {
        @NotNull private UUID categoryId;
        @NotBlank private String title;
        private String scopeEn;
        private String scopeAm;
        private String siteLocation;
        private String region;
        private Double latitude;
        private Double longitude;
        private UUID projectId;
        private BigDecimal budgetMin;
        private BigDecimal budgetMax;
        private String currency;
        private Boolean budgetVisible;
        private List<Organization.OrganizationType> eligibleOrgTypes;
        private Organization.VerificationLevel minVerification;
        private List<String> requiredDocuments;
        private Tender.Visibility visibility;
        private Tender.EvaluationMethod evaluationMethod;
        private Integer weightPrice;
        private Integer weightExperience;
        private Integer weightDuration;
        private Integer weightQuality;
        private LocalDateTime questionsDeadline;
        private LocalDateTime submissionDeadline;
        private LocalDateTime openingAt;
        private LocalDate expectedAwardAt;

        /** Save and publish in one go. */
        private boolean publish;
    }

    @Data
    @Builder
    public static class DocumentResponse {
        private UUID id;
        private String fileName;
        private String contentType;
        private String caption;
        private String url;
    }

    @Data
    @Builder
    public static class QuestionResponse {
        private UUID id;
        private String organizationName;
        private boolean mine;
        private String question;
        private String answer;
        private LocalDateTime askedAt;
        private LocalDateTime answeredAt;
        private boolean published;
    }

    @Data
    @Builder
    public static class InvitationResponse {
        private UUID id;
        private UUID organizationId;
        private String organizationName;
        private Organization.OrganizationType organizationType;
        private String verificationLevel;
        private TenderInvitation.Source source;
        private LocalDateTime notifiedAt;
        private LocalDateTime viewedAt;
        private LocalDateTime declinedAt;
        private boolean bidSubmitted;
    }

    /** What the viewer's organization can do on this tender. */
    @Data
    @Builder
    public static class Eligibility {
        private boolean signedIn;
        private boolean hasOrganization;
        private boolean typeEligible;
        private boolean verificationEligible;
        private boolean invited;
        private boolean owner;
        private boolean canBid;
        private String reason;
    }

    @Data
    @Builder
    public static class TenderResponse {
        private UUID id;
        private String reference;
        private boolean sample;
        private SellerSummary developer;
        private UUID categoryId;
        private String categorySlug;
        private String categoryNameEn;
        private String categoryNameAm;
        private String title;
        private String scopeEn;
        private String scopeAm;
        private String siteLocation;
        private String region;
        private Double latitude;
        private Double longitude;
        private UUID projectId;
        private BigDecimal budgetMin;
        private BigDecimal budgetMax;
        private String currency;
        private boolean budgetVisible;
        private List<Organization.OrganizationType> eligibleOrgTypes;
        private Organization.VerificationLevel minVerification;
        private List<String> requiredDocuments;
        private Tender.Visibility visibility;
        private Tender.EvaluationMethod evaluationMethod;
        private int weightPrice;
        private int weightExperience;
        private int weightDuration;
        private int weightQuality;
        private Tender.Status status;
        private LocalDateTime publishedAt;
        private LocalDateTime questionsDeadline;
        private LocalDateTime submissionDeadline;
        private LocalDateTime openingAt;
        private LocalDate expectedAwardAt;
        private LocalDateTime openedAt;
        private LocalDateTime awardedAt;
        private UUID awardedBidId;
        private String awardedTo;
        private String awardReason;
        private String cancelReason;
        private boolean acceptingBids;
        private long bidCount;
        private long invitationCount;
        private long viewCount;
        private List<DocumentResponse> documents;
        private List<QuestionResponse> questions;
        private Eligibility eligibility;
        private BidResponse myBid;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    public static class BidItemRequest {
        @NotBlank private String description;
        private String unit;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
    }

    @Data
    public static class BidRequest {
        private BigDecimal totalAmount;
        private Boolean vatInclusive;
        private Integer durationDays;
        private LocalDate startAvailableFrom;
        private Integer validityDays;
        private String methodology;
        private String team;
        private String referencesText;
        private List<BidItemRequest> items;
    }

    @Data
    @Builder
    public static class BidItemResponse {
        private UUID id;
        private String description;
        private String unit;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
        private BigDecimal lineTotal;
    }

    @Data
    @Builder
    public static class BidVersionResponse {
        private int versionNo;
        private BigDecimal totalAmount;
        private Integer durationDays;
        private LocalDateTime submittedAt;
    }

    @Data
    @Builder
    public static class BidResponse {
        private UUID id;
        private UUID tenderId;
        private String tenderReference;
        private String tenderTitle;
        private SellerSummary bidder;
        private TenderBid.Status status;
        private int versionNo;
        private LocalDateTime submittedAt;

        /** False while the tender is sealed: amounts and details are withheld. */
        private boolean unsealed;

        private BigDecimal totalAmount;
        private String currency;
        private boolean vatInclusive;
        private Integer durationDays;
        private LocalDate startAvailableFrom;
        private Integer validityDays;
        private String methodology;
        private String team;
        private String referencesText;
        private List<BidItemResponse> items;
        private List<BidVersionResponse> versions;
        private BigDecimal scorePrice;
        private BigDecimal scoreExperience;
        private BigDecimal scoreDuration;
        private BigDecimal scoreQuality;
        private BigDecimal scoreTotal;
        private String evaluatorNotes;
        private LocalDateTime updatedAt;
    }

    @Data
    public static class ScoreRequest {
        private BigDecimal experience;
        private BigDecimal duration;
        private BigDecimal quality;
        private String notes;
    }

    @Data
    public static class ReopenRequest {
        @NotNull private LocalDateTime submissionDeadline;
        private LocalDateTime openingAt;
    }

    @Data
    public static class AwardRequest {
        @NotNull private UUID bidId;
        private String reason;
        private String messageToOthers;
    }

    @Data
    public static class InviteRequest {
        @NotNull private List<UUID> organizationIds;
    }

    @Data
    public static class QuestionRequest {
        @NotBlank private String question;
    }

    @Data
    public static class AnswerRequest {
        @NotBlank private String answer;
        private Boolean publish;
    }

    @Data
    public static class PrefsRequest {
        private Boolean autoInvite;
        private List<UUID> categoryIds;
    }

    @Data
    @Builder
    public static class PrefsResponse {
        private boolean autoInvite;
        private List<UUID> categoryIds;
    }

    @Data
    @Builder
    public static class TenderSummary {
        private long open;
        private long awarded;
        private long developers;
    }
}
