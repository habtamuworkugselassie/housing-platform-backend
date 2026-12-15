package com.housingplatform.ledger.service.impl;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.ledger.domain.FinancialTransaction;
import com.housingplatform.ledger.domain.FinancialTransactionItem;
import com.housingplatform.ledger.domain.LedgerLink;
import com.housingplatform.ledger.domain.LedgerOperation;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.TransactionRelationship;
import com.housingplatform.ledger.dto.LedgerAccountResponse;
import com.housingplatform.ledger.dto.LedgerFilter;
import com.housingplatform.ledger.dto.LedgerItemResponse;
import com.housingplatform.ledger.dto.LedgerLinkResponse;
import com.housingplatform.ledger.dto.LedgerOperationResponse;
import com.housingplatform.ledger.dto.LedgerTransactionResponse;
import com.housingplatform.ledger.dto.LedgerTypeResponse;
import com.housingplatform.ledger.dto.LinkSummaryResponse;
import com.housingplatform.ledger.dto.PurposeSummaryResponse;
import com.housingplatform.ledger.dto.TrialBalanceResponse;
import com.housingplatform.ledger.repository.FinancialAccountRepository;
import com.housingplatform.ledger.repository.FinancialTransactionItemRepository;
import com.housingplatform.ledger.repository.FinancialTransactionRepository;
import com.housingplatform.ledger.repository.LedgerLinkRepository;
import com.housingplatform.ledger.repository.LedgerOperationRepository;
import com.housingplatform.ledger.service.LedgerQueryService;
import com.housingplatform.ledger.type.LedgerTransactionType;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class LedgerQueryServiceImpl implements LedgerQueryService {

    private final FinancialTransactionRepository transactions;
    private final FinancialTransactionItemRepository items;
    private final FinancialAccountRepository accounts;
    private final LedgerOperationRepository operations;
    private final LedgerLinkRepository links;
    private final Map<String, LedgerTransactionType> types;

    public LedgerQueryServiceImpl(
            FinancialTransactionRepository transactions,
            FinancialTransactionItemRepository items,
            FinancialAccountRepository accounts,
            LedgerOperationRepository operations,
            LedgerLinkRepository links,
            List<LedgerTransactionType> types) {
        this.transactions = transactions;
        this.items = items;
        this.accounts = accounts;
        this.operations = operations;
        this.links = links;
        this.types =
                types.stream()
                        .collect(
                                Collectors.toMap(LedgerTransactionType::name, Function.identity()));
    }

    @Override
    public Page<LedgerTransactionResponse> transactions(LedgerFilter filter, Pageable pageable) {
        Pageable newestFirst =
                PageRequest.of(
                        pageable.getPageNumber(),
                        pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<FinancialTransaction> page = transactions.findAll(matching(filter), newestFirst);
        Map<UUID, UUID> reversedBy = reversals(page.map(FinancialTransaction::getId).getContent());
        Map<UUID, List<LedgerLinkResponse>> linked =
                linksOf(page.map(t -> t.getOperation().getId()).getContent());
        return page.map(
                t ->
                        toResponse(
                                t,
                                reversedBy.get(t.getId()),
                                linked.getOrDefault(t.getOperation().getId(), List.of()),
                                null));
    }

    @Override
    public LedgerTransactionResponse transaction(UUID id) {
        FinancialTransaction t =
                transactions
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));
        UUID reversedBy =
                transactions
                        .findByRelatedTransactionIdAndRelationship(
                                id, TransactionRelationship.REVERSING)
                        .map(FinancialTransaction::getId)
                        .orElse(null);
        return toResponse(
                t,
                reversedBy,
                linksOf(List.of(t.getOperation().getId()))
                        .getOrDefault(t.getOperation().getId(), List.of()),
                t.getItems().stream().map(i -> toItem(i, false)).toList());
    }

    @Override
    public List<LedgerAccountResponse> accounts() {
        return accounts.findAllByOrderByAccountCodeAscOwnerNameAsc().stream()
                .sorted(
                        Comparator.comparing((FinancialAccount a) -> a.getAccountCode().number())
                                .thenComparing(
                                        a -> a.getOwnerName() == null ? "" : a.getOwnerName()))
                .map(LedgerQueryServiceImpl::toAccount)
                .toList();
    }

    @Override
    public Page<LedgerItemResponse> statement(UUID accountId, Pageable pageable) {
        if (!accounts.existsById(accountId)) {
            throw new ResourceNotFoundException("Account not found");
        }
        return items.statement(
                        accountId, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()))
                .map(i -> toItem(i, true));
    }

    @Override
    public List<TrialBalanceResponse> trialBalance() {
        Map<Currency, Map<AccountCode, BigDecimal>> byCurrency = new EnumMap<>(Currency.class);
        for (FinancialAccount a : accounts.findAll()) {
            byCurrency
                    .computeIfAbsent(a.getCurrency(), c -> new EnumMap<>(AccountCode.class))
                    .merge(a.getAccountCode(), a.getBalance(), BigDecimal::add);
        }
        List<TrialBalanceResponse> out = new ArrayList<>();
        byCurrency.forEach(
                (currency, totals) -> {
                    List<TrialBalanceResponse.Row> rows = new ArrayList<>();
                    List<TrialBalanceResponse.Row> memo = new ArrayList<>();
                    BigDecimal debit = BigDecimal.ZERO;
                    BigDecimal credit = BigDecimal.ZERO;
                    for (AccountCode code : AccountCode.values()) {
                        BigDecimal balance = totals.get(code);
                        if (balance == null) {
                            continue;
                        }
                        // A balance below zero sits on the account's other side.
                        boolean onDebitSide = code.isNormalDebit() == (balance.signum() >= 0);
                        BigDecimal d = onDebitSide ? balance.abs() : BigDecimal.ZERO;
                        BigDecimal c = onDebitSide ? BigDecimal.ZERO : balance.abs();
                        TrialBalanceResponse.Row row =
                                new TrialBalanceResponse.Row(
                                        code, code.number(), code.title(), code.category(), d, c);
                        if (code.category().isMemo()) {
                            // No money: listed apart and left out of the totals.
                            memo.add(row);
                            continue;
                        }
                        debit = debit.add(d);
                        credit = credit.add(c);
                        rows.add(row);
                    }
                    out.add(
                            new TrialBalanceResponse(
                                    currency,
                                    rows,
                                    memo,
                                    debit,
                                    credit,
                                    debit.compareTo(credit) == 0));
                });
        return out;
    }

    @Override
    public List<LedgerTypeResponse> types() {
        return types.values().stream()
                .map(
                        t ->
                                new LedgerTypeResponse(
                                        t.name(),
                                        t.shortCode(),
                                        t.title(),
                                        t.family(),
                                        t.family().title()))
                .sorted(
                        Comparator.comparing(LedgerTypeResponse::family)
                                .thenComparing(LedgerTypeResponse::title))
                .toList();
    }

    @Override
    public List<PurposeSummaryResponse> byPurpose() {
        return purposeRows(items.totalsByPurpose());
    }

    private static List<PurposeSummaryResponse> purposeRows(List<Object[]> totals) {
        return totals.stream()
                .map(
                        row -> {
                            EntryPurpose purpose = (EntryPurpose) row[0];
                            AccountCode code = (AccountCode) row[1];
                            BigDecimal debit = (BigDecimal) row[3];
                            BigDecimal credit = (BigDecimal) row[4];
                            return new PurposeSummaryResponse(
                                    purpose,
                                    purpose.title(),
                                    code,
                                    code.number(),
                                    code.title(),
                                    (Currency) row[2],
                                    debit,
                                    credit,
                                    code.isNormalDebit()
                                            ? debit.subtract(credit)
                                            : credit.subtract(debit));
                        })
                .sorted(
                        Comparator.comparing(PurposeSummaryResponse::purpose)
                                .thenComparing(PurposeSummaryResponse::accountNumber))
                .toList();
    }

    @Override
    public LedgerOperationResponse operation(UUID operationId) {
        LedgerOperation op =
                operations
                        .findById(operationId)
                        .orElseThrow(() -> new ResourceNotFoundException("Operation not found"));
        List<FinancialTransaction> all =
                transactions.findByOperationIdOrderByCreatedAtAsc(operationId);
        Map<UUID, UUID> reversedBy =
                reversals(all.stream().map(FinancialTransaction::getId).toList());
        List<LedgerLinkResponse> linked =
                linksOf(List.of(operationId)).getOrDefault(operationId, List.of());
        return toOperation(
                op,
                linked,
                all.stream()
                        .map(
                                t ->
                                        toResponse(
                                                t,
                                                reversedBy.get(t.getId()),
                                                List.of(),
                                                t.getItems().stream()
                                                        .map(i -> toItem(i, false))
                                                        .toList()))
                        .toList());
    }

    @Override
    public LinkSummaryResponse linkSummary(LinkType type, UUID refId) {
        List<LedgerLink> found = links.findByLinkTypeAndRefId(type, refId);
        List<UUID> operationIds =
                found.stream().map(l -> l.getOperation().getId()).distinct().toList();
        Map<UUID, List<LedgerLinkResponse>> linked = linksOf(operationIds);
        return new LinkSummaryResponse(
                type,
                type.title(),
                refId,
                found.stream()
                        .map(LedgerLink::getLabel)
                        .filter(l -> l != null)
                        .findFirst()
                        .orElse(null),
                operations.findAllById(operationIds).stream()
                        .sorted(Comparator.comparing(LedgerOperation::getOpenedAt))
                        .map(
                                op ->
                                        toOperation(
                                                op,
                                                linked.getOrDefault(op.getId(), List.of()),
                                                null))
                        .toList(),
                operationIds.isEmpty()
                        ? List.of()
                        : purposeRows(items.totalsByPurposeFor(operationIds)));
    }

    /** The links of these operations, by operation. */
    private Map<UUID, List<LedgerLinkResponse>> linksOf(List<UUID> operationIds) {
        if (operationIds.isEmpty()) {
            return Map.of();
        }
        return links.findByOperationIdIn(operationIds).stream()
                .sorted(
                        Comparator.comparing(LedgerLink::getLinkType)
                                .thenComparing(l -> l.getLabel() == null ? "" : l.getLabel()))
                .collect(
                        Collectors.groupingBy(
                                l -> l.getOperation().getId(),
                                Collectors.mapping(
                                        l ->
                                                new LedgerLinkResponse(
                                                        l.getLinkType(),
                                                        l.getLinkType().title(),
                                                        l.getRefId(),
                                                        l.getLabel(),
                                                        l.getAmount()),
                                        Collectors.toList())));
    }

    private static LedgerOperationResponse toOperation(
            LedgerOperation op,
            List<LedgerLinkResponse> linked,
            List<LedgerTransactionResponse> all) {
        return new LedgerOperationResponse(
                op.getId(),
                op.getKind(),
                op.getKind().title(),
                op.getSubjectId(),
                op.getReference(),
                op.getTitle(),
                op.getBuyerId(),
                op.getBuyerName(),
                op.getSellerId(),
                op.getSellerName(),
                op.getOpenedAt(),
                linked,
                all);
    }

    // ------------------------------------------------------------------ filter

    private static Specification<FinancialTransaction> matching(LedgerFilter f) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (f == null) {
                return cb.conjunction();
            }
            if (f.from() != null) {
                where.add(
                        cb.greaterThanOrEqualTo(
                                root.get("transactionDate"), f.from().atStartOfDay()));
            }
            if (f.to() != null) {
                where.add(
                        cb.lessThan(
                                root.get("transactionDate"), f.to().plusDays(1).atStartOfDay()));
            }
            if (hasText(f.type())) {
                where.add(cb.equal(root.get("type"), f.type()));
            }
            if (hasText(f.sourceType())) {
                where.add(cb.equal(root.get("sourceType"), f.sourceType()));
            }
            if (f.channel() != null) {
                where.add(cb.equal(root.get("channel"), f.channel()));
            }
            if (f.currency() != null) {
                where.add(cb.equal(root.get("currency"), f.currency()));
            }
            if (f.partyId() != null) {
                where.add(
                        cb.or(
                                cb.equal(root.get("payerId"), f.partyId()),
                                cb.equal(root.get("payeeId"), f.partyId())));
            }
            if (f.purpose() != null) {
                Subquery<UUID> forPurpose = query.subquery(UUID.class);
                Root<FinancialTransactionItem> item =
                        forPurpose.from(FinancialTransactionItem.class);
                forPurpose
                        .select(item.get("transaction").get("id"))
                        .where(cb.equal(item.get("purpose"), f.purpose()));
                where.add(root.get("id").in(forPurpose));
            }
            if (f.operationId() != null) {
                where.add(cb.equal(root.get("operation").get("id"), f.operationId()));
            }
            if (f.linkType() != null && f.linkId() != null) {
                Subquery<UUID> linkedOps = query.subquery(UUID.class);
                Root<LedgerLink> link = linkedOps.from(LedgerLink.class);
                linkedOps
                        .select(link.get("operation").get("id"))
                        .where(
                                cb.equal(link.get("linkType"), f.linkType()),
                                cb.equal(link.get("refId"), f.linkId()));
                where.add(root.get("operation").get("id").in(linkedOps));
            }
            if (f.accountCode() != null) {
                Subquery<UUID> onAccount = query.subquery(UUID.class);
                Root<FinancialTransactionItem> item =
                        onAccount.from(FinancialTransactionItem.class);
                onAccount
                        .select(item.get("transaction").get("id"))
                        .where(cb.equal(item.get("accountCode"), f.accountCode()));
                where.add(root.get("id").in(onAccount));
            }
            if (hasText(f.q())) {
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT) + "%";
                where.add(
                        cb.or(
                                cb.like(cb.lower(root.get("referenceNumber")), like),
                                cb.like(cb.lower(root.get("orderReference")), like),
                                cb.like(cb.lower(root.get("externalReference")), like),
                                cb.like(cb.lower(root.get("payerName")), like),
                                cb.like(cb.lower(root.get("payeeName")), like)));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    /** For each of these transactions that was reversed, the transaction that reversed it. */
    private Map<UUID, UUID> reversals(List<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return transactions
                .findByRelatedTransactionIdInAndRelationship(ids, TransactionRelationship.REVERSING)
                .stream()
                .collect(
                        Collectors.toMap(
                                FinancialTransaction::getRelatedTransactionId,
                                FinancialTransaction::getId,
                                (a, b) -> a));
    }

    // ------------------------------------------------------------------ mapping

    private LedgerTransactionResponse toResponse(
            FinancialTransaction t,
            UUID reversedBy,
            List<LedgerLinkResponse> linked,
            List<LedgerItemResponse> itemRows) {
        LedgerTransactionType type = types.get(t.getType());
        return new LedgerTransactionResponse(
                t.getId(),
                t.getReferenceNumber(),
                t.getOperation().getId(),
                t.getOperation().getKind(),
                t.getOperation().getTitle(),
                linked,
                t.getType(),
                type == null ? t.getType() : type.title(),
                t.getPurpose(),
                t.getPurpose().title(),
                t.getTransactionDate(),
                t.getCreatedAt(),
                t.getDescription(),
                t.getAmount(),
                t.getCurrency(),
                t.getGoodsVatAmount(),
                t.getBaseAmount(),
                t.getBaseCurrency(),
                t.getExchangeRate(),
                t.getSourceType(),
                t.getSourceId(),
                t.getOrderReference(),
                t.getChannel(),
                t.getProvider(),
                t.getExternalReference(),
                t.getPayerId(),
                t.getPayerName(),
                t.getPayeeId(),
                t.getPayeeName(),
                t.getRelatedTransactionId(),
                t.getRelationship(),
                reversedBy,
                t.getActorUserId(),
                itemRows);
    }

    private static LedgerItemResponse toItem(FinancialTransactionItem i, boolean withTransaction) {
        FinancialAccount a = i.getAccount();
        FinancialTransaction t = withTransaction ? i.getTransaction() : null;
        return new LedgerItemResponse(
                i.getId(),
                i.getLineNumber(),
                a.getId(),
                i.getAccountCode(),
                i.getPurpose(),
                i.getPurpose().title(),
                i.getAccountCode().number(),
                i.getAccountCode().title(),
                a.getOwnerType(),
                a.getOwnerName(),
                i.getDebitAmount(),
                i.getCreditAmount(),
                i.getBalanceAfter(),
                i.getDescription(),
                t == null ? null : t.getId(),
                t == null ? null : t.getReferenceNumber(),
                t == null ? null : t.getType(),
                t == null ? null : t.getTransactionDate(),
                t == null ? null : t.getOrderReference());
    }

    private static LedgerAccountResponse toAccount(FinancialAccount a) {
        AccountCode code = a.getAccountCode();
        return new LedgerAccountResponse(
                a.getId(),
                code,
                code.number(),
                code.title(),
                code.category(),
                code.isNormalDebit(),
                a.getOwnerType(),
                a.getOwnerKey(),
                a.getOwnerName(),
                a.getCurrency(),
                a.getBalance());
    }
}
