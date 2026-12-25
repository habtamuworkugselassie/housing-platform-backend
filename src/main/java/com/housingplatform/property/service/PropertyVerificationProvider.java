package com.housingplatform.property.service;

import com.housingplatform.property.domain.PropertyVerification;

/**
 * A source a case can be checked against: the reviewers themselves today, a land registry or a
 * licensed partner once an agreement exists. A new source is a new bean of this type; nothing else
 * changes. A source that is down, slow or does not cover the place answers {@link
 * Outcome#MANUAL_REQUIRED}, never a guess.
 */
public interface PropertyVerificationProvider {

    String providerCode();

    PropertyVerification.Method method();

    /** Whether it holds records for this place (a code such as ET-ADDIS-ABABA-BOLE). */
    boolean supports(String jurisdictionCode);

    CheckResult verify(PropertyVerification verification);

    enum Outcome {
        /** The source confirms the case. Shown to the reviewer; a person still decides. */
        CONFIRMED,
        /** The source contradicts the case. */
        CONTRADICTED,
        /** The source covers only part of it. */
        PARTIAL,
        /** Nothing to rely on: the reviewers check it by hand. */
        MANUAL_REQUIRED
    }

    /**
     * @param payloadRef where the source's own answer is kept, when there is one
     */
    record CheckResult(
            Outcome outcome,
            PropertyVerification.Confidence confidence,
            String detail,
            String payloadRef) {

        public static CheckResult manual(String detail) {
            return new CheckResult(Outcome.MANUAL_REQUIRED, null, detail, null);
        }
    }
}
