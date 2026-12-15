package com.housingplatform.loan.service.impl;

import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.dto.LedgerLinkRef;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerBookSource;
import com.housingplatform.loan.domain.LoanApplication;
import com.housingplatform.loan.domain.LoanApplication.LoanApplicationStatus;
import com.housingplatform.loan.repository.LoanApplicationRepository;
import com.housingplatform.loan.service.LoanLedgerBook;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class LoanLedgerBookImpl implements LoanLedgerBook, LedgerBookSource {

    private static final String SOURCE = "LOAN_APPLICATION";

    /** A loan in any of these states was approved at some point. */
    public static final Set<LoanApplicationStatus> APPROVED =
            EnumSet.of(
                    LoanApplicationStatus.APPROVED,
                    LoanApplicationStatus.DISBURSED,
                    LoanApplicationStatus.CLOSED);

    private final Ledger ledger;
    private final LoanApplicationRepository loans;

    @Override
    public void sync(LoanApplication a) {
        facts(a).forEach(ledger::record);
    }

    @Override
    public String bookName() {
        return "Bank loans";
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> expectedFacts() {
        List<LedgerPosting> out = new ArrayList<>();
        loans.findAll().forEach(a -> out.addAll(facts(a)));
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> facts(LoanApplication a) {
        if (a.getId() == null
                || !APPROVED.contains(a.getStatus())
                || a.getApprovedAmount() == null
                || a.getApprovedAmount().signum() <= 0) {
            return List.of();
        }
        List<LedgerLinkRef> links = new ArrayList<>();
        links.add(
                new LedgerLinkRef(
                        LinkType.LOAN_APPLICATION,
                        a.getId(),
                        a.getPurpose(),
                        a.getApprovedAmount()));
        if (a.getPropertyId() != null) {
            links.add(LedgerLinkRef.of(LinkType.PROPERTY, a.getPropertyId(), null));
        }
        String reference = "LOAN-" + a.getId().toString().substring(0, 8).toUpperCase();
        return List.of(
                LedgerPosting.builder()
                        .type(LedgerTypes.LOAN_APPROVED)
                        .purpose(EntryPurpose.LOAN)
                        .operation(
                                new LedgerOperationRef(
                                        OperationKind.LOAN,
                                        a.getId(),
                                        reference,
                                        a.getPurpose() == null ? "Bank loan" : a.getPurpose()))
                        .links(links)
                        .idempotencyKey(SOURCE + ":" + a.getId() + ":APPROVED")
                        .amount(a.getApprovedAmount())
                        .currency(
                                a.getApprovedCurrency() != null
                                        ? a.getApprovedCurrency()
                                        : a.getCurrency())
                        .sourceType(SOURCE)
                        .sourceId(a.getId())
                        .orderReference(reference)
                        .payer(LedgerParty.organization(a.getBankId(), null))
                        .payee(LedgerParty.user(a.getBuyerId(), null))
                        .description("Loan approved by the bank")
                        .build());
    }
}
