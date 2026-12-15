package com.housingplatform.ledger.dto;

import java.time.LocalDateTime;

/**
 * A seller's bank account.
 *
 * @param updatedAt when it was last changed: an account changed just before a payout deserves a
 *     second look
 */
public record PayoutAccountResponse(
        String bankName,
        String accountName,
        String accountNumber,
        String branch,
        LocalDateTime updatedAt) {}
