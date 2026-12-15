package com.housingplatform.ledger.service.impl;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.JournalRequest;
import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.repository.FinancialAccountRepository;
import com.housingplatform.ledger.repository.JournalRequestRepository;
import com.housingplatform.ledger.service.PayoutLimits;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** See {@link PayoutLimits}. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PayoutLimitsImpl implements PayoutLimits {

    private final FinancialAccountRepository accounts;
    private final JournalRequestRepository requests;

    @Override
    public BigDecimal owed(UUID ownerId, Currency currency) {
        return balance(AccountCode.SELLER_PAYABLE, ownerId, currency)
                .subtract(heldBySeller(ownerId, currency));
    }

    @Override
    public BigDecimal heldBySeller(UUID ownerId, Currency currency) {
        return balance(AccountCode.COLLECTED_BY_SELLER, ownerId, currency);
    }

    private BigDecimal balance(AccountCode code, UUID ownerId, Currency currency) {
        return accounts.findByAccountCodeAndOwnerKeyAndCurrency(code, ownerId.toString(), currency)
                .map(FinancialAccount::getBalance)
                .orElse(BigDecimal.ZERO);
    }

    @Override
    public BigDecimal awaitingApproval(UUID ownerId, Currency currency, UUID exceptRequestId) {
        return requests
                .findByKindAndStatus(JournalKind.SELLER_PAYOUT, JournalStatus.PENDING)
                .stream()
                .filter(r -> Objects.equals(r.getPartyId(), ownerId))
                .filter(r -> r.getCurrency() == currency)
                .filter(r -> !Objects.equals(r.getId(), exceptRequestId))
                .map(JournalRequest::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Override
    public BigDecimal available(UUID ownerId, Currency currency, UUID exceptRequestId) {
        return owed(ownerId, currency)
                .subtract(awaitingApproval(ownerId, currency, exceptRequestId))
                .max(BigDecimal.ZERO);
    }
}
