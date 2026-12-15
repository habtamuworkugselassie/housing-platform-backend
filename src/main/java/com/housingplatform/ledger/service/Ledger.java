package com.housingplatform.ledger.service;

import com.housingplatform.ledger.dto.LedgerPosting;
import java.util.UUID;

/**
 * The way into the ledger for every other module: report a fact about money, and it is recorded as
 * a balanced transaction in the caller's database transaction, so the books and the business record
 * change together or not at all.
 */
public interface Ledger {

    /**
     * Records the fact once. Reporting it again with the same idempotency key changes nothing.
     *
     * @return the transaction's id, or null when the amount is zero and there is nothing to record
     */
    UUID record(LedgerPosting posting);

    /**
     * Undoes a transaction with a new one whose items mirror it. A transaction is reversed once.
     *
     * @return the reversing transaction's id
     */
    UUID reverse(UUID transactionId, String reason);

    /** True when this fact has been recorded. */
    boolean isRecorded(String idempotencyKey);

    /** The type this fact was recorded as, or null when it has not been recorded. */
    String recordedType(String idempotencyKey);
}
