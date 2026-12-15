package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.OwnerType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One item, as shown under its transaction or in an account's statement.
 *
 * @param transactionId and the fields after it are filled in a statement, where each item stands
 *     for its transaction
 */
public record LedgerItemResponse(
        UUID id,
        int lineNumber,
        UUID accountId,
        AccountCode accountCode,
        EntryPurpose purpose,
        String purposeTitle,
        int accountNumber,
        String accountTitle,
        OwnerType ownerType,
        String ownerName,
        BigDecimal debitAmount,
        BigDecimal creditAmount,
        BigDecimal balanceAfter,
        String description,
        UUID transactionId,
        String referenceNumber,
        String transactionType,
        LocalDateTime transactionDate,
        String orderReference) {}
