package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;

/**
 * Everything posted for one purpose to one account code, in one currency: how much reservation
 * money is held, how much fee income was earned, how much VAT is set aside.
 *
 * @param net positive on the account's normal side
 */
public record PurposeSummaryResponse(
        EntryPurpose purpose,
        String purposeTitle,
        AccountCode accountCode,
        int accountNumber,
        String accountTitle,
        Currency currency,
        BigDecimal debit,
        BigDecimal credit,
        BigDecimal net) {}
