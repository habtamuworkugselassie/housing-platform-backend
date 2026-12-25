package com.housingplatform.property.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * An official document for a property (title deed, land lease contract, permit). Uploaded by the
 * seller, verified by an admin; verified documents are listed in the Promise to Purchase. The file
 * is private: it is only served through endpoints that check who is asking.
 */
@Entity
@Table(name = "property_documents")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class PropertyDocument extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id", nullable = false)
    private Property property;

    /** A {@link DocumentType} name; stored as text because older rows may hold free text. */
    @Column(nullable = false)
    private String documentType;

    @Column(nullable = false)
    private String fileName;

    /** Storage URL under the private uploads folder; never handed to clients. */
    @Column(nullable = false)
    private String fileUrl;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentStatus status;

    @Column(name = "document_number", length = 100)
    private String documentNumber;

    @Column(name = "issuing_authority")
    private String issuingAuthority;

    @Column(name = "issued_on")
    private LocalDate issuedOn;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    /**
     * Fingerprint of the file, quoted in agreements so the signed text points at this exact file.
     */
    @Column(name = "sha256", length = 64)
    private String sha256;

    @Column(name = "uploaded_by_user_id")
    private UUID uploadedByUserId;

    @Column(name = "reviewed_by_user_id")
    private UUID reviewedByUserId;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_note", columnDefinition = "TEXT")
    private String reviewNote;

    public enum DocumentStatus {
        PENDING,
        VERIFIED,
        REJECTED
    }

    public enum DocumentType {
        /** Title deed / certificate of ownership ("ካርታ"). */
        TITLE_DEED,
        /** Land lease contract with the city administration. */
        LEASE_AGREEMENT,
        BUILDING_PERMIT,
        OCCUPANCY_PERMIT,
        /** The owner's passport, ID or Fayda card. Never shown to a buyer. */
        OWNER_ID,
        /** Power of attorney, when an agent or representative lists for the owner. */
        POWER_OF_ATTORNEY,
        /** The ID of the person who gave the power of attorney. Never shown to a buyer. */
        GRANTOR_ID,
        /** The developer's title for the whole site. */
        MASTER_TITLE,
        /** The allocation or unit agreement of an apartment in a development. */
        UNIT_AGREEMENT,
        /** Tax or lease clearance, or a transfer receipt. */
        TAX_CLEARANCE,
        OTHER;

        /** A buyer may open it once it is verified. Identity papers are for the reviewers only. */
        public boolean shownToBuyers() {
            return this != OWNER_ID && this != GRANTOR_ID && this != POWER_OF_ATTORNEY;
        }

        /** Proves who holds the land: one of these is needed before a case is submitted. */
        public boolean provesTitle() {
            return this == TITLE_DEED || this == LEASE_AGREEMENT || this == MASTER_TITLE;
        }

        public String label() {
            return switch (this) {
                case TITLE_DEED -> "Title deed / certificate of ownership";
                case LEASE_AGREEMENT -> "Land lease contract";
                case BUILDING_PERMIT -> "Building permit";
                case OCCUPANCY_PERMIT -> "Occupancy permit";
                case OWNER_ID -> "Owner's ID, passport or Fayda card";
                case POWER_OF_ATTORNEY -> "Power of attorney";
                case GRANTOR_ID -> "ID of the person who gave the power of attorney";
                case MASTER_TITLE -> "Developer's master title";
                case UNIT_AGREEMENT -> "Allocation or unit agreement";
                case TAX_CLEARANCE -> "Tax or lease clearance, transfer receipt";
                case OTHER -> "Other document";
            };
        }

        public static DocumentType fromStored(String value) {
            try {
                return value == null ? OTHER : DocumentType.valueOf(value);
            } catch (IllegalArgumentException e) {
                return OTHER;
            }
        }
    }
}
