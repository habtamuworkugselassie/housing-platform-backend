package com.housingplatform.property.dto;

/**
 * A reviewer's step on a case: the note or reason, and for a verification the checklist and for how
 * many months it holds.
 */
public record VerificationDecisionRequest(
        String note,
        Boolean ownerMatch,
        Boolean parcelMatch,
        Boolean encumbranceChecked,
        Boolean poaValid,
        Integer validMonths) {}
