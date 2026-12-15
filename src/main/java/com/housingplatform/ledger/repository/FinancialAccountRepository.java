package com.housingplatform.ledger.repository;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.shared.domain.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, UUID> {

    Optional<FinancialAccount> findByAccountCodeAndOwnerKeyAndCurrency(
            AccountCode accountCode, String ownerKey, Currency currency);

    /**
     * Holds the row until the transaction ends, so two postings cannot both read the balance.
     * Written as SQL because the lock clause Hibernate generates is PostgreSQL-only, and the tests
     * run on H2.
     */
    @Query(value = "select * from ledger_accounts where id = :id for update", nativeQuery = true)
    Optional<FinancialAccount> lockById(@Param("id") UUID id);

    List<FinancialAccount> findAllByOrderByAccountCodeAscOwnerNameAsc();

    List<FinancialAccount> findByAccountCode(AccountCode accountCode);

    List<FinancialAccount> findByAccountCodeAndOwnerKey(AccountCode accountCode, String ownerKey);
}
