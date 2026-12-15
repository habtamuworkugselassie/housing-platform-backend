package com.housingplatform.ledger.domain;

/** Where a finance entry stands between being prepared and being posted. */
public enum JournalStatus {
    /** Prepared, waiting for a second person. */
    PENDING,
    /** Approved and posted to the ledger. */
    APPROVED,
    REJECTED,
    /** Withdrawn by the person who prepared it. */
    CANCELLED
}
