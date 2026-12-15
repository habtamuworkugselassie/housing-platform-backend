package com.housingplatform.ledger.service;

import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.UUID;

/** How much a seller can be paid out, read from the ledger and the payouts already prepared. */
public interface PayoutLimits {

    /**
     * What the platform owes the seller now: their payable account, less buyers' money they hold
     * themselves (transfers and cash they took directly for sales not yet completed, or refunds
     * they still have to make from it). Below zero when the seller owes the platform.
     */
    BigDecimal owed(UUID ownerId, Currency currency);

    /** Buyers' money the seller took directly and that no completed sale has settled yet. */
    BigDecimal heldBySeller(UUID ownerId, Currency currency);

    /** Payouts prepared for the seller and not yet decided, leaving out one request. */
    BigDecimal awaitingApproval(UUID ownerId, Currency currency, UUID exceptRequestId);

    /** Owed less what is awaiting approval, never below zero. */
    BigDecimal available(UUID ownerId, Currency currency, UUID exceptRequestId);
}
