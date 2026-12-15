package com.housingplatform.ledger.service;

import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.dto.JournalRequestInput;
import com.housingplatform.ledger.dto.JournalRequestResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Entries finance makes by hand, under a two-person rule: one prepares, a different person
 * approves, and only an approved entry is posted. Nothing reaches the ledger from here on one
 * person's word.
 */
public interface LedgerJournalService {

    /** Prepares an entry as the signed-in person. It waits for someone else to approve. */
    JournalRequestResponse prepare(JournalRequestInput input);

    /**
     * Proposes an entry on behalf of another screen (an amount an admin typed in elsewhere). It has
     * no preparer of its own beyond the person signed in, and the same key is proposed once.
     */
    JournalRequestResponse propose(JournalRequestInput input);

    /** Approves and posts. The approver must not be the person who prepared it. */
    JournalRequestResponse approve(UUID id, String note);

    /** Rejects, with the reason. */
    JournalRequestResponse reject(UUID id, String note);

    /** Withdraws an entry; only the person who prepared it. */
    JournalRequestResponse cancel(UUID id);

    /** Newest first; all of them when the status is null. */
    List<JournalRequestResponse> list(JournalStatus status);

    /**
     * What has been proposed or approved of one kind for one sale: lets a module work out what it
     * has not yet proposed.
     */
    BigDecimal proposedTotal(JournalKind kind, OperationKind operationKind, UUID subjectId);
}
