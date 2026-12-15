package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.AccountCategory;
import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.UUID;

/** An account and what it holds now. The balance is positive on the account's normal side. */
public record LedgerAccountResponse(
        UUID id,
        AccountCode accountCode,
        int accountNumber,
        String accountTitle,
        AccountCategory category,
        boolean normalDebit,
        OwnerType ownerType,
        String ownerKey,
        String ownerName,
        Currency currency,
        BigDecimal balance) {}
