package com.housingplatform.ledger.dto;

import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Whether the books can be trusted: every fact the modules know is recorded, every balance is what
 * its entries add up to, and debits equal credits.
 *
 * @param healthy true when there is nothing to look at in any section
 */
public record IntegrityReport(
        LocalDateTime checkedAt,
        boolean healthy,
        List<BookCheck> books,
        List<AccountMismatch> accountMismatches,
        List<UUID> unbalancedTransactions,
        boolean trialBalanced) {

    /**
     * One module's records against the ledger.
     *
     * @param expected the facts its records say should be in the ledger
     * @param gaps the ones that are missing or recorded with a different amount
     */
    public record BookCheck(String name, int expected, int recorded, List<FactGap> gaps) {}

    /**
     * A fact that is not in the ledger as the module's records have it.
     *
     * @param recordedAmount null when it is missing altogether
     */
    public record FactGap(
            String idempotencyKey,
            String type,
            String orderReference,
            BigDecimal amount,
            Currency currency,
            BigDecimal recordedAmount) {}

    /** An account whose stored balance is not what its entries add up to. */
    public record AccountMismatch(
            UUID accountId, String account, String owner, BigDecimal stored, BigDecimal computed) {}
}
