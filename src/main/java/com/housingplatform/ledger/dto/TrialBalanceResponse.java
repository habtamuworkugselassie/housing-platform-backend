package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.AccountCategory;
import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.List;

/**
 * Every account code's total in one currency. The books are sound when {@code totalDebit} equals
 * {@code totalCredit}. The memorandum accounts (commitments and waivers, no money) are listed apart
 * and are not in the totals.
 */
public record TrialBalanceResponse(
        Currency currency,
        List<Row> rows,
        List<Row> memoRows,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        boolean balanced) {

    /** One account code: its balance sits in the debit or the credit column, by its normal side. */
    public record Row(
            AccountCode accountCode,
            int accountNumber,
            String accountTitle,
            AccountCategory category,
            BigDecimal debit,
            BigDecimal credit) {}
}
