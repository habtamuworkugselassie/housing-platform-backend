package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A finance entry and where it stands.
 *
 * @param mine true when the reader prepared it, and so cannot approve it
 * @param postedReference the ledger reference of the transaction it became
 */
public record JournalRequestResponse(
        UUID id,
        JournalKind kind,
        String kindTitle,
        JournalStatus status,
        BigDecimal amount,
        Currency currency,
        BigDecimal feeAmount,
        String provider,
        OwnerType partyType,
        UUID partyId,
        String partyName,
        String externalReference,
        LocalDate occurredOn,
        String note,
        List<JournalLineInput> lines,
        UUID targetTransactionId,
        OperationKind operationKind,
        UUID operationSubjectId,
        String operationReference,
        String operationTitle,
        UUID preparedBy,
        String preparedByName,
        LocalDateTime preparedAt,
        String decidedByName,
        LocalDateTime decidedAt,
        String decisionNote,
        UUID postedTransactionId,
        String postedReference,
        boolean mine) {}
