package com.housingplatform.ledger.repository;

import com.housingplatform.ledger.domain.FinancialTransactionItem;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialTransactionItemRepository
        extends JpaRepository<FinancialTransactionItem, UUID> {

    @Query(
            value =
                    "select i from FinancialTransactionItem i join fetch i.transaction t"
                            + " where i.account.id = :accountId"
                            + " order by t.createdAt desc, i.lineNumber desc",
            countQuery =
                    "select count(i) from FinancialTransactionItem i"
                            + " where i.account.id = :accountId")
    Page<FinancialTransactionItem> statement(@Param("accountId") UUID accountId, Pageable pageable);

    /** Totals per purpose, account code and currency: [purpose, code, currency, debit, credit]. */
    @Query(
            "select i.purpose, i.accountCode, t.currency, sum(i.debitAmount), sum(i.creditAmount)"
                    + " from FinancialTransactionItem i join i.transaction t"
                    + " group by i.purpose, i.accountCode, t.currency")
    java.util.List<Object[]> totalsByPurpose();

    /** The same totals, for the transactions of these operations only. */
    @Query(
            "select i.purpose, i.accountCode, t.currency, sum(i.debitAmount), sum(i.creditAmount)"
                    + " from FinancialTransactionItem i join i.transaction t"
                    + " where t.operation.id in :operationIds"
                    + " group by i.purpose, i.accountCode, t.currency")
    java.util.List<Object[]> totalsByPurposeFor(
            @Param("operationIds") java.util.Collection<UUID> operationIds);

    /** Per account: what its items add up to, to compare with the stored balance. */
    @Query(
            "select i.account.id, sum(i.debitAmount), sum(i.creditAmount)"
                    + " from FinancialTransactionItem i group by i.account.id")
    java.util.List<Object[]> sumsByAccount();

    /** Transactions whose debits and credits differ; there should be none. */
    @Query(
            "select i.transaction.id from FinancialTransactionItem i group by i.transaction.id"
                    + " having sum(i.debitAmount) <> sum(i.creditAmount)")
    java.util.List<UUID> unbalancedTransactionIds();

    /** Every debit ever posted; equals {@link #totalCredits()} while the books are sound. */
    @Query("select coalesce(sum(i.debitAmount), 0) from FinancialTransactionItem i")
    BigDecimal totalDebits();

    @Query("select coalesce(sum(i.creditAmount), 0) from FinancialTransactionItem i")
    BigDecimal totalCredits();
}
