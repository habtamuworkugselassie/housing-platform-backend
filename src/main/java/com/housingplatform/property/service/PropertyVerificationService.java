package com.housingplatform.property.service;

import com.housingplatform.property.dto.PropertyVerificationRequest;
import com.housingplatform.property.dto.PropertyVerificationResponse;
import com.housingplatform.property.dto.VerificationDecisionRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;

/**
 * The verification of a property: the seller states the parcel and its owner and sends the case
 * with the listing's documents; a reviewer checks it and decides. See {@code
 * docs/PROPERTY_VERIFICATION.md}.
 */
public interface PropertyVerificationService {

    // ---- the seller (or an admin acting on the listing)

    /** The listing's current case; an empty draft when none was started. */
    PropertyVerificationResponse current(UUID propertyId);

    /** Saves what the seller states. Starts a new case when the last one is closed. */
    PropertyVerificationResponse save(UUID propertyId, PropertyVerificationRequest request);

    /** Sends the case to the reviewers with the listing's documents as they are now. */
    PropertyVerificationResponse submit(UUID propertyId);

    // ---- the reviewers

    Page<PropertyVerificationResponse> adminList(Map<String, String> params);

    PropertyVerificationResponse adminGet(UUID id);

    long countWaiting();

    PropertyVerificationResponse startReview(UUID id);

    PropertyVerificationResponse requestInfo(UUID id, String note);

    /** Verified on the evidence: the checklist must be complete. */
    PropertyVerificationResponse verify(UUID id, VerificationDecisionRequest decision);

    /** Verified by a super admin's decision, with a mandatory reason. */
    PropertyVerificationResponse override(UUID id, VerificationDecisionRequest decision);

    PropertyVerificationResponse reject(UUID id, String reason);

    /** A super admin withdraws a verification. */
    PropertyVerificationResponse revoke(UUID id, String reason);

    PropertyVerificationResponse note(UUID id, String internalNotes);

    // ---- the platform itself

    /** Verifications past their date become EXPIRED. Returns how many. */
    int expireDue();
}
