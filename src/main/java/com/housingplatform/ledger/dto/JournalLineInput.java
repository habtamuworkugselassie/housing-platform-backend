package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.OwnerType;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * One line of a manual entry: a debit or a credit to one account.
 *
 * @param ownerType whose account; null or PLATFORM for the platform's own
 * @param ownerId the user's or the organization's id
 * @param ownerName shown in the books; for a provider it is also the key
 */
public record JournalLineInput(
        AccountCode accountCode,
        OwnerType ownerType,
        UUID ownerId,
        String ownerName,
        BigDecimal debit,
        BigDecimal credit,
        String note) {}
