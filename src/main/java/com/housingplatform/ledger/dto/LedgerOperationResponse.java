package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.OperationKind;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A sale or deal with everything the ledger holds about it: what it concerns and every transaction
 * recorded for it, oldest first.
 */
public record LedgerOperationResponse(
        UUID id,
        OperationKind kind,
        String kindTitle,
        UUID subjectId,
        String reference,
        String title,
        UUID buyerId,
        String buyerName,
        UUID sellerId,
        String sellerName,
        LocalDateTime openedAt,
        List<LedgerLinkResponse> links,
        List<LedgerTransactionResponse> transactions) {}
