package com.housingplatform.ledger.service.impl;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.ledger.domain.LedgerOperation;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.repository.FinancialAccountRepository;
import com.housingplatform.ledger.repository.LedgerOperationRepository;
import com.housingplatform.ledger.service.LedgerAccounts;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LedgerAccountsImpl implements LedgerAccounts {

    private final FinancialAccountRepository accounts;
    private final LedgerOperationRepository operations;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public UUID idOf(AccountCode code, LedgerParty owner, Currency currency) {
        String key = owner.key();
        return accounts.findByAccountCodeAndOwnerKeyAndCurrency(code, key, currency)
                .map(FinancialAccount::getId)
                .orElseGet(() -> open(code, owner, key, currency));
    }

    private UUID open(AccountCode code, LedgerParty owner, String key, Currency currency) {
        try {
            return accounts.saveAndFlush(
                            FinancialAccount.builder()
                                    .accountCode(code)
                                    .ownerType(owner.type())
                                    .ownerKey(key)
                                    .ownerName(owner.name())
                                    .currency(currency)
                                    .balance(BigDecimal.ZERO)
                                    .createdAt(LocalDateTime.now())
                                    .build())
                    .getId();
        } catch (DataIntegrityViolationException raced) {
            // Another posting opened it a moment ago; its row is what we want.
            throw new AccountOpenedElsewhereException(raced);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public UUID operationIdOf(LedgerOperationRef ref, LedgerParty buyer, LedgerParty seller) {
        String key = ref.key();
        return operations
                .findByKindAndSubjectKey(ref.kind(), key)
                .map(LedgerOperation::getId)
                .orElseGet(() -> open(ref, key, buyer, seller));
    }

    private UUID open(LedgerOperationRef ref, String key, LedgerParty buyer, LedgerParty seller) {
        try {
            return operations
                    .saveAndFlush(
                            LedgerOperation.builder()
                                    .kind(ref.kind())
                                    .subjectKey(key)
                                    .subjectId(ref.subjectId())
                                    .reference(ref.reference())
                                    .title(ref.title())
                                    .buyerId(buyer == null ? null : buyer.id())
                                    .buyerName(buyer == null ? null : buyer.name())
                                    .sellerId(seller == null ? null : seller.id())
                                    .sellerName(seller == null ? null : seller.name())
                                    .openedAt(LocalDateTime.now())
                                    .build())
                    .getId();
        } catch (DataIntegrityViolationException raced) {
            throw new AccountOpenedElsewhereException(raced);
        }
    }

    /** Tells the caller to look the account up again, outside the failed transaction. */
    public static class AccountOpenedElsewhereException extends RuntimeException {
        AccountOpenedElsewhereException(Throwable cause) {
            super(cause);
        }
    }
}
