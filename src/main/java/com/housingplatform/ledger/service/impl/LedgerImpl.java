package com.housingplatform.ledger.service.impl;

import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.ledger.domain.FinancialTransaction;
import com.housingplatform.ledger.domain.FinancialTransactionItem;
import com.housingplatform.ledger.domain.LedgerLink;
import com.housingplatform.ledger.domain.LedgerOperation;
import com.housingplatform.ledger.domain.TransactionRelationship;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerLinkRef;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.repository.FinancialAccountRepository;
import com.housingplatform.ledger.repository.FinancialTransactionRepository;
import com.housingplatform.ledger.repository.LedgerLinkRepository;
import com.housingplatform.ledger.repository.LedgerOperationRepository;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerAccounts;
import com.housingplatform.ledger.service.impl.LedgerAccountsImpl.AccountOpenedElsewhereException;
import com.housingplatform.ledger.type.LedgerTransactionType;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class LedgerImpl implements Ledger {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String REVERSAL_SHORT_CODE = "RV";

    private final FinancialTransactionRepository transactions;
    private final FinancialAccountRepository accounts;
    private final LedgerAccounts accountOpener;
    private final LedgerOperationRepository operations;
    private final LedgerLinkRepository links;
    private final Map<String, LedgerTransactionType> types;

    public LedgerImpl(
            FinancialTransactionRepository transactions,
            FinancialAccountRepository accounts,
            LedgerAccounts accountOpener,
            LedgerOperationRepository operations,
            LedgerLinkRepository links,
            List<LedgerTransactionType> types) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.accountOpener = accountOpener;
        this.operations = operations;
        this.links = links;
        this.types =
                types.stream()
                        .collect(
                                Collectors.toMap(LedgerTransactionType::name, Function.identity()));
    }

    @Override
    public UUID record(LedgerPosting posting) {
        require(posting.idempotencyKey() != null, "A posting needs an idempotency key");
        require(posting.currency() != null, "A posting needs a currency");
        require(posting.sourceType() != null, "A posting needs a source type");
        require(posting.purpose() != null, "A posting needs a purpose");
        require(posting.operation() != null, "A posting needs the operation it belongs to");
        if (posting.amount() == null || posting.amount().signum() == 0) {
            return null;
        }
        require(posting.amount().signum() > 0, "A posting's amount cannot be negative");
        var existing = transactions.findByIdempotencyKey(posting.idempotencyKey());
        if (existing.isPresent()) {
            return existing.get().getId();
        }
        LedgerTransactionType type = types.get(posting.type());
        require(type != null, "Unknown ledger transaction type " + posting.type());

        List<LedgerLine> lines = type.lines(posting).stream().filter(l -> !l.isZero()).toList();
        requireBalanced(lines);

        LedgerOperation operation = operation(posting);
        link(operation, posting.links());

        FinancialTransaction tx =
                FinancialTransaction.builder()
                        .referenceNumber(reference(type.shortCode()))
                        .operation(operation)
                        .goodsVatAmount(posting.goodsVatAmount())
                        .baseAmount(posting.baseAmount())
                        .baseCurrency(posting.baseCurrency())
                        .exchangeRate(posting.exchangeRate())
                        .type(type.name())
                        .purpose(posting.purpose())
                        .transactionDate(
                                posting.occurredAt() != null
                                        ? posting.occurredAt()
                                        : LocalDateTime.now())
                        .description(
                                cut(
                                        posting.description() != null
                                                ? posting.description()
                                                : type.title(),
                                        500))
                        .amount(posting.amount())
                        .currency(posting.currency())
                        .idempotencyKey(posting.idempotencyKey())
                        .sourceType(posting.sourceType())
                        .sourceId(posting.sourceId())
                        .orderReference(posting.orderReference())
                        .channel(posting.channel())
                        .provider(posting.provider())
                        .externalReference(cut(posting.externalReference(), 255))
                        .payerId(posting.payer() == null ? null : posting.payer().id())
                        .payerName(posting.payer() == null ? null : posting.payer().name())
                        .payeeId(posting.payee() == null ? null : posting.payee().id())
                        .payeeName(posting.payee() == null ? null : posting.payee().name())
                        .actorUserId(
                                posting.actorUserId() != null
                                        ? posting.actorUserId()
                                        : UserContext.getCurrentUserIdOrNull())
                        .createdAt(LocalDateTime.now())
                        .build();
        post(tx, lines, posting);
        return transactions.save(tx).getId();
    }

    @Override
    public UUID reverse(UUID transactionId, String reason) {
        FinancialTransaction original =
                transactions
                        .findById(transactionId)
                        .orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));
        require(reason != null && !reason.isBlank(), "Say why the transaction is reversed");
        if (original.getRelationship() == TransactionRelationship.REVERSING) {
            throw new BusinessException("A reversal cannot itself be reversed");
        }
        if (transactions
                .findByRelatedTransactionIdAndRelationship(
                        transactionId, TransactionRelationship.REVERSING)
                .isPresent()) {
            throw new BusinessException(
                    "Transaction " + original.getReferenceNumber() + " is already reversed");
        }
        FinancialTransaction tx =
                FinancialTransaction.builder()
                        .referenceNumber(reference(REVERSAL_SHORT_CODE))
                        .operation(original.getOperation())
                        .goodsVatAmount(original.getGoodsVatAmount())
                        .baseAmount(original.getBaseAmount())
                        .baseCurrency(original.getBaseCurrency())
                        .exchangeRate(original.getExchangeRate())
                        .type(original.getType())
                        .purpose(original.getPurpose())
                        .transactionDate(LocalDateTime.now())
                        .description(
                                cut(
                                        "Reversal of "
                                                + original.getReferenceNumber()
                                                + ": "
                                                + reason.trim(),
                                        500))
                        .amount(original.getAmount())
                        .currency(original.getCurrency())
                        .idempotencyKey("REVERSAL:" + original.getId())
                        .sourceType(original.getSourceType())
                        .sourceId(original.getSourceId())
                        .orderReference(original.getOrderReference())
                        .channel(original.getChannel())
                        .provider(original.getProvider())
                        .externalReference(original.getExternalReference())
                        .payerId(original.getPayerId())
                        .payerName(original.getPayerName())
                        .payeeId(original.getPayeeId())
                        .payeeName(original.getPayeeName())
                        .relatedTransactionId(original.getId())
                        .relationship(TransactionRelationship.REVERSING)
                        .actorUserId(UserContext.getCurrentUserIdOrNull())
                        .createdAt(LocalDateTime.now())
                        .build();
        // The same accounts, debit and credit swapped.
        List<FinancialTransactionItem> mirrored = new ArrayList<>(original.getItems());
        mirrored.sort(Comparator.comparing(i -> i.getAccount().getId()));
        Map<UUID, FinancialAccount> locked = new HashMap<>();
        for (FinancialTransactionItem item : mirrored) {
            locked.computeIfAbsent(item.getAccount().getId(), this::lock);
        }
        for (FinancialTransactionItem item : original.getItems()) {
            FinancialAccount account = locked.get(item.getAccount().getId());
            tx.getItems()
                    .add(
                            FinancialTransactionItem.builder()
                                    .transaction(tx)
                                    .lineNumber(item.getLineNumber())
                                    .account(account)
                                    .accountCode(item.getAccountCode())
                                    .purpose(item.getPurpose())
                                    .debitAmount(item.getCreditAmount())
                                    .creditAmount(item.getDebitAmount())
                                    .balanceAfter(
                                            account.apply(
                                                    item.getCreditAmount(), item.getDebitAmount()))
                                    .description("Reversal")
                                    .build());
        }
        return transactions.save(tx).getId();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isRecorded(String idempotencyKey) {
        return transactions.findByIdempotencyKey(idempotencyKey).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public String recordedType(String idempotencyKey) {
        return transactions
                .findByIdempotencyKey(idempotencyKey)
                .map(FinancialTransaction::getType)
                .orElse(null);
    }

    // ------------------------------------------------------------------ posting

    /**
     * Debits must equal credits, to the cent. This is the rule that makes it a ledger: a type that
     * breaks it is a bug, and the business operation fails with it rather than leave the books
     * wrong.
     */
    private static void requireBalanced(List<LedgerLine> lines) {
        require(!lines.isEmpty(), "A transaction needs at least two items");
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (LedgerLine l : lines) {
            require(
                    l.debit().signum() >= 0 && l.credit().signum() >= 0,
                    "An item's amount cannot be negative");
            require(
                    l.debit().signum() == 0 || l.credit().signum() == 0,
                    "An item is a debit or a credit, not both");
            debit = debit.add(l.debit());
            credit = credit.add(l.credit());
        }
        require(
                debit.compareTo(credit) == 0,
                "Unbalanced transaction: debits " + debit + ", credits " + credit);
    }

    /** Locks the accounts in one fixed order, then applies the items and keeps each new balance. */
    private void post(FinancialTransaction tx, List<LedgerLine> lines, LedgerPosting posting) {
        Currency currency = posting.currency();
        Map<LedgerLine, UUID> accountIds = new HashMap<>();
        for (LedgerLine l : lines) {
            accountIds.put(l, accountId(l, currency));
        }
        Map<UUID, FinancialAccount> locked = new HashMap<>();
        accountIds.values().stream().distinct().sorted().forEach(id -> locked.put(id, lock(id)));
        int lineNumber = 1;
        for (LedgerLine l : lines) {
            FinancialAccount account = locked.get(accountIds.get(l));
            tx.getItems()
                    .add(
                            FinancialTransactionItem.builder()
                                    .transaction(tx)
                                    .lineNumber(lineNumber++)
                                    .account(account)
                                    .accountCode(l.code())
                                    .purpose(l.purpose() != null ? l.purpose() : posting.purpose())
                                    .debitAmount(l.debit())
                                    .creditAmount(l.credit())
                                    .balanceAfter(account.apply(l.debit(), l.credit()))
                                    .description(cut(l.note(), 255))
                                    .build());
        }
    }

    private LedgerOperation operation(LedgerPosting posting) {
        UUID id;
        try {
            id = accountOpener.operationIdOf(posting.operation(), posting.payer(), posting.payee());
        } catch (AccountOpenedElsewhereException raced) {
            id = accountOpener.operationIdOf(posting.operation(), posting.payer(), posting.payee());
        }
        return operations.getReferenceById(id);
    }

    /** Links each record to the operation once; a record already linked is left as it is. */
    private void link(LedgerOperation operation, List<LedgerLinkRef> refs) {
        if (refs == null) {
            return;
        }
        for (LedgerLinkRef ref : refs) {
            if (ref == null || ref.refId() == null || ref.type() == null) {
                continue;
            }
            if (!links.existsByOperationIdAndLinkTypeAndRefId(
                    operation.getId(), ref.type(), ref.refId())) {
                links.save(
                        LedgerLink.builder()
                                .operation(operation)
                                .linkType(ref.type())
                                .refId(ref.refId())
                                .label(cut(ref.label(), 255))
                                .amount(ref.amount())
                                .build());
            }
        }
    }

    private UUID accountId(LedgerLine l, Currency currency) {
        try {
            return accountOpener.idOf(l.code(), l.owner(), currency);
        } catch (AccountOpenedElsewhereException raced) {
            return accountOpener.idOf(l.code(), l.owner(), currency);
        }
    }

    private FinancialAccount lock(UUID id) {
        return accounts.lockById(id)
                .orElseThrow(() -> new IllegalStateException("Ledger account " + id + " is gone"));
    }

    private static String reference(String shortCode) {
        String serial = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        return shortCode
                + "-"
                + LocalDateTime.now().format(DAY)
                + "-"
                + serial.toUpperCase(Locale.ROOT);
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalStateException(message);
        }
    }
}
