package com.housingplatform.ledger.service;

import com.housingplatform.ledger.dto.JournalRequestResponse;
import com.housingplatform.ledger.dto.PayableResponse;
import com.housingplatform.ledger.dto.PayoutAccountInput;
import com.housingplatform.ledger.dto.PayoutAccountResponse;
import com.housingplatform.ledger.dto.PayoutRequestInput;
import com.housingplatform.ledger.dto.SellerPayoutsResponse;
import java.util.List;
import java.util.UUID;

/**
 * Paying sellers what the platform holds for them. What is owed is read from the ledger, never
 * typed: a payout is prepared against it by one person and posted when a second approves.
 */
public interface LedgerPayoutService {

    /** Every seller with money owed either way, the largest amounts first. */
    List<PayableResponse> payables();

    /** Prepares a payout; it waits for a second person. Refused above what can be paid out. */
    JournalRequestResponse prepare(PayoutRequestInput input);

    /** A seller's own view. */
    SellerPayoutsResponse mine(UUID organizationId);

    PayoutAccountResponse saveAccount(UUID organizationId, PayoutAccountInput input);
}
