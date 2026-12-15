package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.domain.TransactionRelationship;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A transaction as an administrator reads it.
 *
 * @param typeTitle the type in words
 * @param links the records the transaction's sale concerns: the property, the listings, the tender
 * @param items null in a list; the debit and credit lines when one transaction is opened
 * @param reversedById the transaction that undid this one, if any
 */
public record LedgerTransactionResponse(
        UUID id,
        String referenceNumber,
        UUID operationId,
        OperationKind operationKind,
        String operationTitle,
        List<LedgerLinkResponse> links,
        String type,
        String typeTitle,
        EntryPurpose purpose,
        String purposeTitle,
        LocalDateTime transactionDate,
        LocalDateTime createdAt,
        String description,
        BigDecimal amount,
        Currency currency,
        BigDecimal goodsVatAmount,
        BigDecimal baseAmount,
        Currency baseCurrency,
        BigDecimal exchangeRate,
        String sourceType,
        UUID sourceId,
        String orderReference,
        MoneyChannel channel,
        String provider,
        String externalReference,
        UUID payerId,
        String payerName,
        UUID payeeId,
        String payeeName,
        UUID relatedTransactionId,
        TransactionRelationship relationship,
        UUID reversedById,
        UUID actorUserId,
        List<LedgerItemResponse> items) {}
