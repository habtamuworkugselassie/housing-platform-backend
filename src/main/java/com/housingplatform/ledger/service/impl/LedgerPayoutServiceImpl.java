package com.housingplatform.ledger.service.impl;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.ledger.domain.FinancialTransaction;
import com.housingplatform.ledger.domain.FinancialTransactionItem;
import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.ledger.domain.PayoutAccount;
import com.housingplatform.ledger.dto.JournalRequestInput;
import com.housingplatform.ledger.dto.JournalRequestResponse;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.dto.PayableResponse;
import com.housingplatform.ledger.dto.PayoutAccountInput;
import com.housingplatform.ledger.dto.PayoutAccountResponse;
import com.housingplatform.ledger.dto.PayoutRequestInput;
import com.housingplatform.ledger.dto.SellerPayoutsResponse;
import com.housingplatform.ledger.repository.FinancialAccountRepository;
import com.housingplatform.ledger.repository.FinancialTransactionItemRepository;
import com.housingplatform.ledger.repository.FinancialTransactionRepository;
import com.housingplatform.ledger.repository.PayoutAccountRepository;
import com.housingplatform.ledger.service.LedgerJournalService;
import com.housingplatform.ledger.service.LedgerPayoutService;
import com.housingplatform.ledger.service.PayoutAccounts;
import com.housingplatform.ledger.service.PayoutLimits;
import com.housingplatform.ledger.type.LedgerTransactionType;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.security.UserContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class LedgerPayoutServiceImpl implements LedgerPayoutService, PayoutAccounts {

    /** How many movements a seller's page shows. */
    private static final int LINES = 200;

    private final FinancialAccountRepository accounts;
    private final FinancialTransactionRepository transactions;
    private final FinancialTransactionItemRepository items;
    private final PayoutAccountRepository payoutAccounts;
    private final PayoutLimits limits;
    private final LedgerJournalService journal;
    private final Map<String, String> typeTitles;

    public LedgerPayoutServiceImpl(
            FinancialAccountRepository accounts,
            FinancialTransactionRepository transactions,
            FinancialTransactionItemRepository items,
            PayoutAccountRepository payoutAccounts,
            PayoutLimits limits,
            LedgerJournalService journal,
            List<LedgerTransactionType> types) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.items = items;
        this.payoutAccounts = payoutAccounts;
        this.limits = limits;
        this.journal = journal;
        this.typeTitles =
                types.stream()
                        .collect(
                                Collectors.toMap(
                                        LedgerTransactionType::name,
                                        LedgerTransactionType::title,
                                        (a, b) -> a));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PayableResponse> payables() {
        Map<String, FinancialTransaction> lastPayout = new HashMap<>();
        for (FinancialTransaction t :
                transactions.findByTypeOrderByCreatedAtDesc(LedgerTypes.SELLER_PAYOUT)) {
            if (t.getPayeeId() != null) {
                lastPayout.putIfAbsent(t.getPayeeId() + ":" + t.getCurrency(), t);
            }
        }
        // A seller appears when either of their two accounts holds something.
        Map<String, FinancialAccount> sellers = new LinkedHashMap<>();
        for (AccountCode code :
                List.of(AccountCode.SELLER_PAYABLE, AccountCode.COLLECTED_BY_SELLER)) {
            for (FinancialAccount a : accounts.findByAccountCode(code)) {
                sellers.putIfAbsent(a.getOwnerKey() + ":" + a.getCurrency(), a);
            }
        }
        List<PayableResponse> out = new ArrayList<>();
        for (FinancialAccount a : sellers.values()) {
            UUID ownerId = id(a.getOwnerKey());
            if (ownerId == null) {
                continue;
            }
            BigDecimal owed = limits.owed(ownerId, a.getCurrency());
            BigDecimal held = limits.heldBySeller(ownerId, a.getCurrency());
            BigDecimal awaiting = limits.awaitingApproval(ownerId, a.getCurrency(), null);
            if (owed.signum() == 0 && held.signum() == 0 && awaiting.signum() == 0) {
                continue;
            }
            FinancialTransaction last = lastPayout.get(ownerId + ":" + a.getCurrency());
            out.add(
                    new PayableResponse(
                            a.getOwnerType(),
                            ownerId,
                            a.getOwnerName(),
                            a.getCurrency(),
                            owed,
                            held,
                            awaiting,
                            owed.subtract(awaiting).max(BigDecimal.ZERO),
                            last == null ? null : last.getCreatedAt(),
                            last == null ? null : last.getAmount(),
                            account(a.getOwnerType(), a.getOwnerKey()).orElse(null)));
        }
        out.sort(Comparator.comparing(PayableResponse::available).reversed());
        return out;
    }

    @Override
    public JournalRequestResponse prepare(PayoutRequestInput in) {
        FinancialAccount payable =
                accounts.findByAccountCodeAndOwnerKeyAndCurrency(
                                AccountCode.SELLER_PAYABLE, in.ownerId().toString(), in.currency())
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "Nothing is owed to this seller in "
                                                        + in.currency().getCode()));
        return journal.prepare(
                JournalRequestInput.builder()
                        .kind(JournalKind.SELLER_PAYOUT)
                        .amount(in.amount())
                        .currency(in.currency())
                        .partyType(payable.getOwnerType())
                        .partyId(in.ownerId())
                        .partyName(payable.getOwnerName())
                        .externalReference(in.externalReference())
                        .occurredOn(in.occurredOn())
                        .note(in.note())
                        .build());
    }

    @Override
    @Transactional(readOnly = true)
    public SellerPayoutsResponse mine(UUID organizationId) {
        String key = organizationId.toString();
        List<FinancialTransaction> payouts =
                transactions.findByTypeAndPayeeIdOrderByCreatedAtDesc(
                        LedgerTypes.SELLER_PAYOUT, organizationId);
        List<SellerPayoutsResponse.Balance> balances = new ArrayList<>();
        List<SellerPayoutsResponse.Line> lines = new ArrayList<>();
        // A balance per currency the seller has money in, held by the platform or by themselves.
        Set<Currency> currencies = new LinkedHashSet<>();
        for (AccountCode code :
                List.of(AccountCode.SELLER_PAYABLE, AccountCode.COLLECTED_BY_SELLER)) {
            accounts.findByAccountCodeAndOwnerKey(code, key)
                    .forEach(a -> currencies.add(a.getCurrency()));
        }
        for (Currency currency : currencies) {
            BigDecimal paidOut =
                    payouts.stream()
                            .filter(t -> t.getCurrency() == currency)
                            .map(FinancialTransaction::getAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
            balances.add(
                    new SellerPayoutsResponse.Balance(
                            currency,
                            limits.owed(organizationId, currency),
                            limits.heldBySeller(organizationId, currency),
                            limits.awaitingApproval(organizationId, currency, null),
                            paidOut));
        }
        for (FinancialAccount a :
                accounts.findByAccountCodeAndOwnerKey(AccountCode.SELLER_PAYABLE, key)) {
            for (FinancialTransactionItem i :
                    items.statement(a.getId(), PageRequest.of(0, LINES)).getContent()) {
                FinancialTransaction t = i.getTransaction();
                lines.add(
                        new SellerPayoutsResponse.Line(
                                i.getId(),
                                t.getTransactionDate() != null
                                        ? t.getTransactionDate()
                                        : t.getCreatedAt(),
                                t.getReferenceNumber(),
                                t.getType(),
                                typeTitles.getOrDefault(t.getType(), t.getType()),
                                i.getDescription(),
                                t.getOrderReference(),
                                LedgerTypes.SELLER_PAYOUT.equals(t.getType())
                                        ? t.getExternalReference()
                                        : null,
                                a.getCurrency(),
                                i.getCreditAmount(),
                                i.getDebitAmount(),
                                i.getBalanceAfter()));
            }
        }
        lines.sort(Comparator.comparing(SellerPayoutsResponse.Line::date).reversed());
        return new SellerPayoutsResponse(
                account(OwnerType.ORGANIZATION, key).orElse(null), balances, lines);
    }

    @Override
    public PayoutAccountResponse saveAccount(UUID organizationId, PayoutAccountInput in) {
        String key = organizationId.toString();
        PayoutAccount a =
                payoutAccounts
                        .findByOwnerTypeAndOwnerKey(OwnerType.ORGANIZATION, key)
                        .orElseGet(
                                () ->
                                        PayoutAccount.builder()
                                                .ownerType(OwnerType.ORGANIZATION)
                                                .ownerKey(key)
                                                .build());
        if (a.getOwnerName() == null) {
            accounts.findByAccountCodeAndOwnerKey(AccountCode.SELLER_PAYABLE, key).stream()
                    .map(FinancialAccount::getOwnerName)
                    .filter(n -> n != null && !n.isBlank())
                    .findFirst()
                    .ifPresent(a::setOwnerName);
        }
        a.setBankName(in.bankName().trim());
        a.setAccountName(blankToNull(in.accountName()));
        a.setAccountNumber(in.accountNumber().trim());
        a.setBranch(blankToNull(in.branch()));
        a.setUpdatedBy(UserContext.getCurrentUserIdOrNull());
        a.setUpdatedAt(LocalDateTime.now());
        return toResponse(payoutAccounts.save(a));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PayoutAccountResponse> ofOrganization(UUID organizationId) {
        return organizationId == null
                ? Optional.empty()
                : account(OwnerType.ORGANIZATION, organizationId.toString());
    }

    private Optional<PayoutAccountResponse> account(OwnerType type, String key) {
        return payoutAccounts
                .findByOwnerTypeAndOwnerKey(type, key)
                .map(LedgerPayoutServiceImpl::toResponse);
    }

    private static PayoutAccountResponse toResponse(PayoutAccount a) {
        return new PayoutAccountResponse(
                a.getBankName(),
                a.getAccountName(),
                a.getAccountNumber(),
                a.getBranch(),
                a.getUpdatedAt());
    }

    private static UUID id(String ownerKey) {
        try {
            return UUID.fromString(ownerKey);
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
