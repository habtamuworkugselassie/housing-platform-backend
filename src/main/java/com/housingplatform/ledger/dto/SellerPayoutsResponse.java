package com.housingplatform.ledger.dto;

import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * What a seller sees about their own money: what the platform owes them, what is on its way, and
 * every sale and payout behind those figures.
 */
public record SellerPayoutsResponse(
        PayoutAccountResponse account, List<Balance> balances, List<Line> lines) {

    /**
     * @param owed net of buyers' money the seller holds; below zero when the seller owes the
     *     platform (its fee on a sale they collected themselves, say)
     * @param heldBySeller buyers' money the seller took directly for sales not yet completed
     * @param onItsWay payouts prepared and waiting for finance's second approval
     * @param paidOut everything paid out so far
     */
    public record Balance(
            Currency currency,
            BigDecimal owed,
            BigDecimal heldBySeller,
            BigDecimal onItsWay,
            BigDecimal paidOut) {}

    /**
     * One movement on the seller's account.
     *
     * @param detail what this line of the transaction is: proceeds, or the part already collected
     * @param added money that became owed to the seller
     * @param taken money paid out, refunded on their behalf, or the platform's fee on a sale they
     *     collected themselves
     */
    public record Line(
            UUID id,
            LocalDateTime date,
            String referenceNumber,
            String type,
            String title,
            String detail,
            String orderReference,
            String externalReference,
            Currency currency,
            BigDecimal added,
            BigDecimal taken,
            BigDecimal balanceAfter) {}
}
