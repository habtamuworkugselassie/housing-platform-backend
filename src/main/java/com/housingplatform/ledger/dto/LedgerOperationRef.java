package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.OperationKind;
import java.util.UUID;

/**
 * The sale or deal a posting belongs to.
 *
 * @param subjectId the order's, reservation's or tender's id
 * @param reference the number a person would search for
 * @param title what it is, in a few words: the property's or the package's name
 */
public record LedgerOperationRef(
        OperationKind kind, UUID subjectId, String reference, String title) {

    /** A finance entry that belongs to no sale, grouped under a name such as the provider's. */
    public static LedgerOperationRef finance(String name) {
        return new LedgerOperationRef(OperationKind.FINANCE_ENTRY, null, name, name);
    }

    /** What tells this operation from another of its kind. */
    public String key() {
        return subjectId != null ? subjectId.toString() : reference;
    }
}
