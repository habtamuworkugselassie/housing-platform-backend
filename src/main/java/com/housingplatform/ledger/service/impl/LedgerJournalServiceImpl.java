package com.housingplatform.ledger.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.FinancialTransaction;
import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.JournalRequest;
import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.ledger.dto.JournalLineInput;
import com.housingplatform.ledger.dto.JournalRequestInput;
import com.housingplatform.ledger.dto.JournalRequestResponse;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.repository.FinancialTransactionRepository;
import com.housingplatform.ledger.repository.JournalRequestRepository;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerJournalService;
import com.housingplatform.ledger.service.PayoutLimits;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class LedgerJournalServiceImpl implements LedgerJournalService {

    private static final TypeReference<List<JournalLineInput>> LINES = new TypeReference<>() {};

    private final JournalRequestRepository requests;
    private final FinancialTransactionRepository transactions;
    private final Ledger ledger;
    private final PayoutLimits payoutLimits;
    private final ObjectMapper json;

    @Override
    public JournalRequestResponse prepare(JournalRequestInput input) {
        validate(input);
        return toResponse(requests.save(build(input)));
    }

    @Override
    public JournalRequestResponse propose(JournalRequestInput input) {
        if (input.requestKey() != null) {
            var existing = requests.findByRequestKey(input.requestKey());
            if (existing.isPresent()) {
                return toResponse(existing.get());
            }
        }
        validate(input);
        return toResponse(requests.save(build(input)));
    }

    @Override
    public JournalRequestResponse approve(UUID id, String note) {
        JournalRequest r = pending(id);
        UUID me = UserContext.getCurrentUserId();
        if (Objects.equals(r.getPreparedBy(), me)) {
            throw new BusinessException(
                    "An entry is approved by a second person: you prepared this one");
        }
        if (r.getKind() == JournalKind.SELLER_PAYOUT) {
            // What is owed may have fallen since the payout was prepared: a refund, say.
            BigDecimal owed = payoutLimits.owed(r.getPartyId(), r.getCurrency());
            need(
                    r.getAmount().compareTo(owed) <= 0,
                    "The seller is now owed "
                            + owed
                            + " "
                            + r.getCurrency().getCode()
                            + ", less than this payout. Reject it and prepare a new one");
        }
        UUID posted =
                r.getKind() == JournalKind.REVERSAL
                        ? ledger.reverse(r.getTargetTransactionId(), r.getNote())
                        : ledger.record(posting(r));
        r.setStatus(JournalStatus.APPROVED);
        r.setPostedTransactionId(posted);
        decided(r, note);
        return toResponse(requests.save(r));
    }

    @Override
    public JournalRequestResponse reject(UUID id, String note) {
        JournalRequest r = pending(id);
        if (note == null || note.isBlank()) {
            throw new BusinessException("Say why the entry is rejected");
        }
        r.setStatus(JournalStatus.REJECTED);
        decided(r, note);
        return toResponse(requests.save(r));
    }

    @Override
    public JournalRequestResponse cancel(UUID id) {
        JournalRequest r = pending(id);
        if (r.getPreparedBy() != null
                && !Objects.equals(r.getPreparedBy(), UserContext.getCurrentUserId())) {
            throw new BusinessException("Only the person who prepared an entry can withdraw it");
        }
        r.setStatus(JournalStatus.CANCELLED);
        decided(r, null);
        return toResponse(requests.save(r));
    }

    @Override
    @Transactional(readOnly = true)
    public List<JournalRequestResponse> list(JournalStatus status) {
        List<JournalRequest> found =
                status == null
                        ? requests.findTop200ByOrderByPreparedAtDesc()
                        : requests.findByStatusOrderByPreparedAtDesc(status);
        return found.stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal proposedTotal(JournalKind kind, OperationKind operationKind, UUID subjectId) {
        return requests
                .findByKindAndOperationKindAndOperationSubjectIdAndStatusIn(
                        kind,
                        operationKind,
                        subjectId,
                        EnumSet.of(JournalStatus.PENDING, JournalStatus.APPROVED))
                .stream()
                .map(JournalRequest::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ------------------------------------------------------------------ rules per kind

    private void validate(JournalRequestInput in) {
        JournalKind kind = in.kind();
        if (kind == null) {
            throw new BusinessException("Say what kind of entry this is");
        }
        if (kind == JournalKind.REVERSAL) {
            if (in.targetTransactionId() == null
                    || !transactions.existsById(in.targetTransactionId())) {
                throw new BusinessException("Choose the transaction to reverse");
            }
            need(in.note() != null && !in.note().isBlank(), "Say why the transaction is reversed");
            return;
        }
        need(in.currency() != null, "Choose the currency");
        if (kind == JournalKind.MANUAL_JOURNAL) {
            need(in.note() != null && !in.note().isBlank(), "Say what the entry is for");
            need(in.lines() != null && in.lines().size() >= 2, "An entry needs at least two lines");
            BigDecimal debit = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            for (JournalLineInput l : in.lines()) {
                need(l.accountCode() != null, "Every line needs an account");
                BigDecimal d = nz(l.debit());
                BigDecimal c = nz(l.credit());
                need(d.signum() >= 0 && c.signum() >= 0, "A line's amount cannot be negative");
                need(
                        (d.signum() > 0) != (c.signum() > 0),
                        "A line is a debit or a credit, not both and not neither");
                debit = debit.add(d);
                credit = credit.add(c);
            }
            need(
                    debit.compareTo(credit) == 0,
                    "The lines do not balance: debits " + debit + ", credits " + credit);
            return;
        }
        need(in.amount() != null && in.amount().signum() > 0, "Enter an amount above zero");
        need(
                in.externalReference() != null && !in.externalReference().isBlank(),
                "Give the bank or provider reference of the money movement");
        switch (kind) {
            case PROVIDER_SETTLEMENT -> {
                need(in.provider() != null && !in.provider().isBlank(), "Choose the provider");
                need(
                        nz(in.feeAmount()).signum() >= 0
                                && nz(in.feeAmount()).compareTo(in.amount()) < 0,
                        "The provider's charges must be less than the amount settled");
            }
            case SELLER_PAYOUT -> {
                need(
                        in.partyId() != null && in.partyName() != null,
                        "Choose the seller paid out to");
                BigDecimal available = payoutLimits.available(in.partyId(), in.currency(), null);
                need(
                        in.amount().compareTo(available) <= 0,
                        "At most "
                                + available
                                + " "
                                + in.currency().getCode()
                                + " can be paid out to this seller: what they are owed, less"
                                + " payouts already waiting for approval");
            }
            case OFFLINE_SPONSORSHIP_PAYMENT -> need(
                    in.operation() != null && in.operation().subjectId() != null,
                    "Choose the reservation the payment is for");
            default -> {}
        }
    }

    /** The posting an approved request becomes. */
    private LedgerPosting posting(JournalRequest r) {
        LedgerParty party =
                r.getPartyName() == null && r.getPartyId() == null
                        ? null
                        : new LedgerParty(
                                r.getPartyType() == null
                                        ? OwnerType.ORGANIZATION
                                        : r.getPartyType(),
                                r.getPartyId(),
                                r.getPartyName());
        LedgerOperationRef given =
                r.getOperationKind() == null
                        ? null
                        : new LedgerOperationRef(
                                r.getOperationKind(),
                                r.getOperationSubjectId(),
                                r.getOperationReference(),
                                r.getOperationTitle());
        LedgerPosting.LedgerPostingBuilder p =
                LedgerPosting.builder()
                        .idempotencyKey("JOURNAL:" + r.getId())
                        .amount(r.getAmount())
                        .currency(r.getCurrency())
                        .sourceType("FINANCE_ENTRY")
                        .sourceId(r.getId())
                        .orderReference(r.getOperationReference())
                        .externalReference(r.getExternalReference())
                        .occurredAt(
                                r.getOccurredOn() == null ? null : r.getOccurredOn().atStartOfDay())
                        .description(
                                r.getKind().title()
                                        + (r.getNote() == null ? "" : ": " + r.getNote()))
                        // The books show who asked for it; the request shows who approved.
                        .actorUserId(r.getPreparedBy());
        return switch (r.getKind()) {
            case PROVIDER_SETTLEMENT -> p.type(LedgerTypes.PROVIDER_SETTLEMENT)
                    .purpose(EntryPurpose.SETTLEMENT)
                    .operation(or(given, "Provider settlements: " + r.getProvider()))
                    .provider(r.getProvider())
                    .feeAmount(r.getFeeAmount())
                    .channel(MoneyChannel.BANK_TRANSFER)
                    .build();
            case SELLER_PAYOUT -> p.type(LedgerTypes.SELLER_PAYOUT)
                    .purpose(EntryPurpose.PAYOUT)
                    .operation(or(given, "Payouts: " + r.getPartyName()))
                    .payee(party)
                    .channel(MoneyChannel.BANK_TRANSFER)
                    .build();
            case VAT_REMITTED -> p.type(LedgerTypes.VAT_REMITTED)
                    .purpose(EntryPurpose.VAT)
                    .operation(or(given, "VAT paid over"))
                    .channel(MoneyChannel.BANK_TRANSFER)
                    .build();
            case RETAINED_RELEASED -> p.type(LedgerTypes.RETAINED_RELEASED)
                    .purpose(EntryPurpose.CANCELLATION_RETAINED)
                    .operation(or(given, "Retained shares released"))
                    .payee(party)
                    .build();
            case OFFLINE_SPONSORSHIP_PAYMENT -> p.type(LedgerTypes.SPONSORSHIP_RECEIVED)
                    .purpose(EntryPurpose.SPONSORSHIP)
                    .operation(given)
                    .payer(party)
                    .channel(MoneyChannel.BANK_TRANSFER)
                    .build();
            case MANUAL_JOURNAL -> {
                List<LedgerLine> lines =
                        lines(r).stream().map(LedgerJournalServiceImpl::line).toList();
                yield p.type(LedgerTypes.MANUAL_JOURNAL)
                        .purpose(EntryPurpose.ADJUSTMENT)
                        .operation(or(given, "Manual entries"))
                        .amount(
                                lines.stream()
                                        .map(LedgerLine::debit)
                                        .reduce(BigDecimal.ZERO, BigDecimal::add))
                        .manualLines(lines)
                        .build();
            }
            case REVERSAL -> throw new IllegalStateException("A reversal is not a posting");
        };
    }

    private static LedgerLine line(JournalLineInput l) {
        LedgerParty owner =
                l.ownerType() == null || l.ownerType() == OwnerType.PLATFORM
                        ? LedgerParty.PLATFORM
                        : new LedgerParty(l.ownerType(), l.ownerId(), l.ownerName());
        return nz(l.debit()).signum() > 0
                ? LedgerLine.debit(l.accountCode(), owner, l.debit(), l.note())
                : LedgerLine.credit(l.accountCode(), owner, l.credit(), l.note());
    }

    private static LedgerOperationRef or(LedgerOperationRef given, String financeName) {
        return given != null ? given : LedgerOperationRef.finance(financeName);
    }

    // ------------------------------------------------------------------ helpers

    private JournalRequest build(JournalRequestInput in) {
        LedgerOperationRef op = in.operation();
        return JournalRequest.builder()
                .kind(in.kind())
                .status(JournalStatus.PENDING)
                .amount(in.amount())
                .currency(in.currency())
                .feeAmount(in.feeAmount())
                .provider(blankToNull(in.provider()))
                .partyType(in.partyType())
                .partyId(in.partyId())
                .partyName(blankToNull(in.partyName()))
                .externalReference(blankToNull(in.externalReference()))
                .occurredOn(in.occurredOn())
                .note(blankToNull(in.note()))
                .linesJson(in.lines() == null ? null : write(in.lines()))
                .targetTransactionId(in.targetTransactionId())
                .operationKind(op == null ? null : op.kind())
                .operationSubjectId(op == null ? null : op.subjectId())
                .operationReference(op == null ? null : op.reference())
                .operationTitle(op == null ? null : op.title())
                .requestKey(in.requestKey())
                .preparedBy(UserContext.getCurrentUserIdOrNull())
                .preparedByName(currentName())
                .preparedAt(LocalDateTime.now())
                .build();
    }

    private JournalRequest pending(UUID id) {
        JournalRequest r =
                requests.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Entry not found"));
        if (r.getStatus() != JournalStatus.PENDING) {
            throw new BusinessException("This entry has already been decided");
        }
        return r;
    }

    private void decided(JournalRequest r, String note) {
        r.setDecidedBy(UserContext.getCurrentUserIdOrNull());
        r.setDecidedByName(currentName());
        r.setDecidedAt(LocalDateTime.now());
        r.setDecisionNote(blankToNull(note));
    }

    private static String currentName() {
        try {
            return UserContext.getCurrentUserEmail();
        } catch (RuntimeException noOne) {
            return null;
        }
    }

    private List<JournalLineInput> lines(JournalRequest r) {
        if (r.getLinesJson() == null) {
            return List.of();
        }
        try {
            return json.readValue(r.getLinesJson(), LINES);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable lines on entry " + r.getId(), e);
        }
    }

    private String write(List<JournalLineInput> lines) {
        try {
            return json.writeValueAsString(lines);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the entry's lines", e);
        }
    }

    private JournalRequestResponse toResponse(JournalRequest r) {
        String postedReference =
                r.getPostedTransactionId() == null
                        ? null
                        : transactions
                                .findById(r.getPostedTransactionId())
                                .map(FinancialTransaction::getReferenceNumber)
                                .orElse(null);
        return new JournalRequestResponse(
                r.getId(),
                r.getKind(),
                r.getKind().title(),
                r.getStatus(),
                r.getAmount(),
                r.getCurrency(),
                r.getFeeAmount(),
                r.getProvider(),
                r.getPartyType(),
                r.getPartyId(),
                r.getPartyName(),
                r.getExternalReference(),
                r.getOccurredOn(),
                r.getNote(),
                lines(r),
                r.getTargetTransactionId(),
                r.getOperationKind(),
                r.getOperationSubjectId(),
                r.getOperationReference(),
                r.getOperationTitle(),
                r.getPreparedBy(),
                r.getPreparedByName(),
                r.getPreparedAt(),
                r.getDecidedByName(),
                r.getDecidedAt(),
                r.getDecisionNote(),
                r.getPostedTransactionId(),
                postedReference,
                r.getPreparedBy() != null
                        && Objects.equals(r.getPreparedBy(), UserContext.getCurrentUserIdOrNull()));
    }

    private static void need(boolean ok, String message) {
        if (!ok) {
            throw new BusinessException(message);
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
