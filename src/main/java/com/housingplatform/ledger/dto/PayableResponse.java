package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * What one seller is owed in one currency.
 *
 * @param owed what the platform owes them, net of buyers' money they hold themselves; below zero
 *     when they owe the platform (its fee on a sale they collected themselves, say)
 * @param heldBySeller buyers' money the seller took directly for sales not yet completed
 * @param awaitingApproval payouts prepared and not yet approved
 * @param available what can still be paid out: owed less what is awaiting approval, never below
 *     zero
 * @param account where to send it; null until the seller gives one
 */
public record PayableResponse(
        OwnerType ownerType,
        UUID ownerId,
        String ownerName,
        Currency currency,
        BigDecimal owed,
        BigDecimal heldBySeller,
        BigDecimal awaitingApproval,
        BigDecimal available,
        LocalDateTime lastPayoutAt,
        BigDecimal lastPayoutAmount,
        PayoutAccountResponse account) {}
