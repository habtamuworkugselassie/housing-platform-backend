package com.housingplatform.property.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A verification case for a property: what the seller states about the parcel and its owner, the
 * documents it rests on ({@link PropertyVerificationDocument}, the existing property documents) and
 * where its review stands. A property may have several over time; the newest is the current one. A
 * badge from it is the platform's own check, never a legal guarantee of title.
 */
@Entity
@Table(name = "property_verifications")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class PropertyVerification extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id", nullable = false)
    private Property property;

    /** Where the land office is: ET-ADDIS-ABABA-BOLE. Made from the city and the sub-city. */
    @Column(name = "jurisdiction_code", length = 80)
    private String jurisdictionCode;

    @Column(name = "sub_city", length = 120)
    private String subCity;

    @Column(length = 60)
    private String woreda;

    @Column(name = "house_number", length = 60)
    private String houseNumber;

    /** The parcel's number on the title deed (UPIC), as the seller typed it. */
    @Column(name = "parcel_upic", length = 120)
    private String parcelUpic;

    /** The same number in one spelling (letters and digits, upper case), to find it twice. */
    @Column(name = "parcel_key", length = 120)
    private String parcelKey;

    @Column(name = "unit_number", length = 60)
    private String unitNumber;

    @Column(name = "title_deed_ref", length = 120)
    private String titleDeedRef;

    @Column(name = "owner_name")
    private String ownerName;

    /**
     * The owner's Fayda number, for an individual seller. Optional until Fayda sign-in is connected
     * (the owner, 2026-12-25); never shown on a public page.
     */
    @Column(name = "owner_fayda_number", length = 40)
    private String ownerFaydaNumber;

    /** Listed by an agent or representative of the owner: a power of attorney is then needed. */
    @Column(name = "listed_by_representative", nullable = false)
    @Builder.Default
    private Boolean listedByRepresentative = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Method method = Method.MANUAL;

    @Column(name = "provider_code", length = 60)
    private String providerCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "confidence_level", length = 20)
    private Confidence confidenceLevel;

    /** Verified by a super admin's decision, not on the checklist; the reason is mandatory. */
    @Column(name = "is_manual_override", nullable = false)
    @Builder.Default
    private Boolean manualOverride = false;

    @Column(name = "override_reason", columnDefinition = "TEXT")
    private String overrideReason;

    @Column(name = "owner_match")
    private Boolean ownerMatch;

    @Column(name = "parcel_match")
    private Boolean parcelMatch;

    @Column(name = "encumbrance_checked")
    private Boolean encumbranceChecked;

    @Column(name = "poa_valid")
    private Boolean poaValid;

    /** Another listing states the same parcel and unit. */
    @Column(name = "duplicate_parcel", nullable = false)
    @Builder.Default
    private Boolean duplicateParcel = false;

    @Column(name = "submitted_by_user_id")
    private UUID submittedByUserId;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "verified_by_user_id")
    private UUID verifiedByUserId;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    /** What the reviewer asked the seller for (NEEDS_INFO). */
    @Column(name = "info_request", columnDefinition = "TEXT")
    private String infoRequest;

    /** For admins only. */
    @Column(name = "internal_notes", columnDefinition = "TEXT")
    private String internalNotes;

    public enum Status {
        DRAFT,
        PENDING,
        IN_REVIEW,
        NEEDS_INFO,
        VERIFIED,
        REJECTED,
        EXPIRED,
        REVOKED;

        /** Waiting for an admin. */
        public boolean inQueue() {
            return this == PENDING || this == IN_REVIEW;
        }

        /** The seller may change the case. */
        public boolean editable() {
            return this == DRAFT || this == NEEDS_INFO;
        }
    }

    public enum Method {
        MANUAL,
        PARTNER,
        GOV_API
    }

    public enum Confidence {
        LOW,
        MEDIUM,
        HIGH
    }
}
