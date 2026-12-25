package com.housingplatform.property.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.housingplatform.property.domain.PropertyVerification;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

/**
 * A verification case as the seller and the reviewers read it. What only a reviewer may see
 * (internal notes, the checklist, the audit log, other listings on the same parcel) is left out for
 * a seller.
 */
@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PropertyVerificationResponse {
    /** Null while the seller has not started a case. */
    private UUID id;

    private UUID propertyId;
    private String propertyTitle;
    private String propertyCity;
    private PropertyVerification.Status status;
    private PropertyVerification.Method method;
    private String providerCode;
    private PropertyVerification.Confidence confidenceLevel;
    private String jurisdictionCode;
    private String subCity;
    private String woreda;
    private String houseNumber;
    private String parcelUpic;
    private String unitNumber;
    private String titleDeedRef;
    private String ownerName;
    private String ownerFaydaNumber;
    private Boolean listedByRepresentative;

    /** COMPANY when a real-estate company lists it (its TIN is its identity), else INDIVIDUAL. */
    private String sellerKind;

    private UUID companyId;
    private String companyName;
    private String companyTin;
    private String companyVerificationLevel;

    private String infoRequest;
    private String rejectionReason;
    private Boolean manualOverride;
    private String overrideReason;
    private Boolean duplicateParcel;
    private LocalDateTime submittedAt;
    private LocalDateTime verifiedAt;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;

    /** The seller may still change it. */
    private boolean editable;

    /** What is still needed before it can be sent, in plain sentences. Empty: ready to send. */
    private List<String> missing;

    private List<CaseDocument> documents;

    /** The kinds of document a seller can upload, as the server names them. */
    private List<DocumentKind> documentTypes;

    // ---- reviewers only
    private String internalNotes;
    private Boolean ownerMatch;
    private Boolean parcelMatch;
    private Boolean encumbranceChecked;
    private Boolean poaValid;
    private String submittedByName;
    private String verifiedByName;
    private List<SameParcel> sameParcel;
    private List<AuditEntry> auditLog;

    /**
     * A document of the case; {@code changedSinceSubmitted} when the stored file is not the one
     * sent.
     */
    public record CaseDocument(PropertyDocumentResponse document, boolean changedSinceSubmitted) {}

    public record DocumentKind(String value, String label, boolean shownToBuyers) {}

    /** Another listing that states the same parcel and unit. */
    public record SameParcel(
            UUID verificationId,
            UUID propertyId,
            String propertyTitle,
            PropertyVerification.Status status) {}

    public record AuditEntry(
            PropertyVerification.Status fromStatus,
            PropertyVerification.Status toStatus,
            String actorName,
            String actorRole,
            String notes,
            LocalDateTime createdAt) {}
}
