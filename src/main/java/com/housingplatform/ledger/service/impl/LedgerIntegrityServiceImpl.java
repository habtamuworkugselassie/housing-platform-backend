package com.housingplatform.ledger.service.impl;

import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.ledger.domain.FinancialTransaction;
import com.housingplatform.ledger.dto.IntegrityReport;
import com.housingplatform.ledger.dto.IntegrityReport.AccountMismatch;
import com.housingplatform.ledger.dto.IntegrityReport.BookCheck;
import com.housingplatform.ledger.dto.IntegrityReport.FactGap;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.RepairResult;
import com.housingplatform.ledger.dto.TrialBalanceResponse;
import com.housingplatform.ledger.repository.FinancialAccountRepository;
import com.housingplatform.ledger.repository.FinancialTransactionItemRepository;
import com.housingplatform.ledger.repository.FinancialTransactionRepository;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerBookSource;
import com.housingplatform.ledger.service.LedgerIntegrityService;
import com.housingplatform.ledger.service.LedgerQueryService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class LedgerIntegrityServiceImpl implements LedgerIntegrityService {

    private final List<LedgerBookSource> books;
    private final FinancialTransactionRepository transactions;
    private final FinancialTransactionItemRepository items;
    private final FinancialAccountRepository accounts;
    private final LedgerQueryService query;
    private final Ledger ledger;

    @Override
    @Transactional(readOnly = true)
    public IntegrityReport check() {
        List<BookCheck> checks = new ArrayList<>();
        boolean healthy = true;
        for (LedgerBookSource book : books) {
            BookCheck c = check(book);
            healthy &= c.gaps().isEmpty();
            checks.add(c);
        }
        List<AccountMismatch> mismatches = accountMismatches();
        List<UUID> unbalanced = items.unbalancedTransactionIds();
        boolean trial = query.trialBalance().stream().allMatch(TrialBalanceResponse::balanced);
        healthy &= mismatches.isEmpty() && unbalanced.isEmpty() && trial;
        return new IntegrityReport(
                LocalDateTime.now(), healthy, checks, mismatches, unbalanced, trial);
    }

    @Override
    @Transactional
    public RepairResult repair() {
        int recorded = 0;
        int open = 0;
        for (LedgerBookSource book : books) {
            for (LedgerPosting fact : book.expectedFacts()) {
                if (fact.amount() == null || fact.amount().signum() <= 0) {
                    continue;
                }
                var existing = transactions.findByIdempotencyKey(fact.idempotencyKey());
                if (existing.isEmpty()) {
                    ledger.record(fact);
                    recorded++;
                } else if (existing.get().getAmount().compareTo(fact.amount()) != 0) {
                    open++;
                }
            }
            book.proposeEntries();
        }
        return new RepairResult(recorded, open);
    }

    /** Every night: record what is missing, and say so loudly if the books do not add up. */
    @Scheduled(cron = "0 20 2 * * *", zone = "Africa/Addis_Ababa")
    public void nightly() {
        try {
            RepairResult repaired = repair();
            if (repaired.recorded() > 0) {
                log.warn(
                        "Ledger: {} fact(s) were missing and have been recorded",
                        repaired.recorded());
            }
            IntegrityReport report = check();
            if (!report.healthy()) {
                log.error(
                        "Ledger integrity: {} gap(s), {} account mismatch(es), {} unbalanced"
                                + " transaction(s), trial balance {}",
                        report.books().stream().mapToInt(b -> b.gaps().size()).sum(),
                        report.accountMismatches().size(),
                        report.unbalancedTransactions().size(),
                        report.trialBalanced() ? "equal" : "NOT equal");
            }
        } catch (RuntimeException e) {
            log.error("Ledger integrity check failed", e);
        }
    }

    private BookCheck check(LedgerBookSource book) {
        List<LedgerPosting> expected =
                book.expectedFacts().stream()
                        .filter(f -> f.amount() != null && f.amount().signum() > 0)
                        .toList();
        List<FactGap> gaps = new ArrayList<>();
        int recorded = 0;
        for (LedgerPosting fact : expected) {
            BigDecimal recordedAmount =
                    transactions
                            .findByIdempotencyKey(fact.idempotencyKey())
                            .map(FinancialTransaction::getAmount)
                            .orElse(null);
            if (recordedAmount != null && recordedAmount.compareTo(fact.amount()) == 0) {
                recorded++;
                continue;
            }
            gaps.add(
                    new FactGap(
                            fact.idempotencyKey(),
                            fact.type(),
                            fact.orderReference(),
                            fact.amount(),
                            fact.currency(),
                            recordedAmount));
        }
        return new BookCheck(book.bookName(), expected.size(), recorded, gaps);
    }

    /** Accounts whose stored balance is not what their entries add up to. */
    private List<AccountMismatch> accountMismatches() {
        Map<UUID, BigDecimal[]> sums = new HashMap<>();
        for (Object[] row : items.sumsByAccount()) {
            sums.put((UUID) row[0], new BigDecimal[] {(BigDecimal) row[1], (BigDecimal) row[2]});
        }
        List<AccountMismatch> out = new ArrayList<>();
        for (FinancialAccount a : accounts.findAll()) {
            BigDecimal[] s =
                    sums.getOrDefault(
                            a.getId(), new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal computed =
                    a.getAccountCode().isNormalDebit() ? s[0].subtract(s[1]) : s[1].subtract(s[0]);
            if (computed.compareTo(a.getBalance()) != 0) {
                out.add(
                        new AccountMismatch(
                                a.getId(),
                                a.getAccountCode().number() + " " + a.getAccountCode().title(),
                                a.getOwnerName(),
                                a.getBalance(),
                                computed));
            }
        }
        return out;
    }
}
