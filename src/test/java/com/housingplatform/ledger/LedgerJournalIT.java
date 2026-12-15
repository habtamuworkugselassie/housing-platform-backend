package com.housingplatform.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.ledger.domain.TransactionRelationship;
import com.housingplatform.ledger.dto.JournalLineInput;
import com.housingplatform.ledger.dto.JournalRequestInput;
import com.housingplatform.ledger.dto.JournalRequestResponse;
import com.housingplatform.ledger.dto.LedgerItemResponse;
import com.housingplatform.ledger.dto.LedgerTransactionResponse;
import com.housingplatform.ledger.service.LedgerJournalService;
import com.housingplatform.ledger.service.LedgerQueryService;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Entries finance makes by hand: one person prepares, a different person approves. */
class LedgerJournalIT extends BaseIntegrationTest {

    @Autowired LedgerJournalService journal;
    @Autowired LedgerQueryService query;

    private final UUID preparer = UUID.randomUUID();
    private final UUID approver = UUID.randomUUID();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void actAs(UUID userId) {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(userId.toString())
                        .claim("scope", "finance")
                        .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(jwt, null, "ROLE_FINANCE"));
    }

    private JournalRequestInput.JournalRequestInputBuilder settlement() {
        return JournalRequestInput.builder()
                .kind(JournalKind.PROVIDER_SETTLEMENT)
                .amount(new BigDecimal("64000"))
                .feeAmount(new BigDecimal("1600"))
                .currency(Currency.ETB)
                .provider("CHAPA-" + UUID.randomUUID().toString().substring(0, 6))
                .externalReference("STL-2026-12-14");
    }

    @Test
    void nothingIsPostedUntilASecondPersonApproves() {
        actAs(preparer);
        JournalRequestResponse prepared = journal.prepare(settlement().build());
        assertThat(prepared.status()).isEqualTo(JournalStatus.PENDING);
        assertThat(prepared.postedTransactionId()).isNull();
        assertThat(prepared.mine()).isTrue();

        // The person who prepared it cannot approve it.
        assertThatThrownBy(() -> journal.approve(prepared.id(), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("second person");

        actAs(approver);
        JournalRequestResponse approved = journal.approve(prepared.id(), "Matches the statement");
        assertThat(approved.status()).isEqualTo(JournalStatus.APPROVED);
        assertThat(approved.postedReference()).startsWith("PS-");

        // The bank got the payout less the provider's charges; the provider owes that much less.
        List<LedgerItemResponse> items = query.transaction(approved.postedTransactionId()).items();
        assertThat(items).hasSize(3);
        assertThat(items.get(0).accountCode()).isEqualTo(AccountCode.PLATFORM_BANK);
        assertThat(items.get(0).debitAmount()).isEqualByComparingTo("62400");
        assertThat(items.get(1).accountCode()).isEqualTo(AccountCode.PROVIDER_CHARGES);
        assertThat(items.get(1).purpose()).isEqualTo(EntryPurpose.PROVIDER_CHARGES);
        assertThat(items.get(1).debitAmount()).isEqualByComparingTo("1600");
        assertThat(items.get(2).accountCode()).isEqualTo(AccountCode.GATEWAY_CLEARING);
        assertThat(items.get(2).creditAmount()).isEqualByComparingTo("64000");

        // Decided once.
        assertThatThrownBy(() -> journal.approve(prepared.id(), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already been decided");
    }

    @Test
    void aRejectionNeedsAReasonAndPostsNothing() {
        actAs(preparer);
        JournalRequestResponse prepared = journal.prepare(settlement().build());
        actAs(approver);
        assertThatThrownBy(() -> journal.reject(prepared.id(), " "))
                .isInstanceOf(BusinessException.class);
        JournalRequestResponse rejected = journal.reject(prepared.id(), "Amount is wrong");
        assertThat(rejected.status()).isEqualTo(JournalStatus.REJECTED);
        assertThat(rejected.postedTransactionId()).isNull();
    }

    @Test
    void onlyThePreparerWithdrawsAnEntry() {
        actAs(preparer);
        JournalRequestResponse prepared = journal.prepare(settlement().build());
        actAs(approver);
        assertThatThrownBy(() -> journal.cancel(prepared.id()))
                .isInstanceOf(BusinessException.class);
        actAs(preparer);
        assertThat(journal.cancel(prepared.id()).status()).isEqualTo(JournalStatus.CANCELLED);
    }

    @Test
    void anEntryIsRefusedWhenItIsIncompleteOrDoesNotBalance() {
        actAs(preparer);
        assertThatThrownBy(() -> journal.prepare(settlement().externalReference(null).build()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("reference");
        assertThatThrownBy(
                        () ->
                                journal.prepare(
                                        settlement().feeAmount(new BigDecimal("64000")).build()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(
                        () ->
                                journal.prepare(
                                        JournalRequestInput.builder()
                                                .kind(JournalKind.SELLER_PAYOUT)
                                                .amount(new BigDecimal("100"))
                                                .currency(Currency.ETB)
                                                .externalReference("FT1")
                                                .build()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("seller");
        assertThatThrownBy(
                        () -> journal.prepare(manual(new BigDecimal("500"), new BigDecimal("400"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("do not balance");
    }

    private static JournalRequestInput manual(BigDecimal debit, BigDecimal credit) {
        return JournalRequestInput.builder()
                .kind(JournalKind.MANUAL_JOURNAL)
                .currency(Currency.ETB)
                .note("Bank charge not recorded in November")
                .lines(
                        List.of(
                                new JournalLineInput(
                                        AccountCode.ADJUSTMENTS,
                                        OwnerType.PLATFORM,
                                        null,
                                        null,
                                        debit,
                                        null,
                                        "Bank charge"),
                                new JournalLineInput(
                                        AccountCode.PLATFORM_BANK,
                                        null,
                                        null,
                                        null,
                                        null,
                                        credit,
                                        "Bank charge")))
                .build();
    }

    @Test
    void aManualEntryPostsItsOwnLinesAndAReversalGoesThroughTheSameTwoPeople() {
        actAs(preparer);
        JournalRequestResponse prepared =
                journal.prepare(manual(new BigDecimal("500"), new BigDecimal("500")));
        actAs(approver);
        JournalRequestResponse posted = journal.approve(prepared.id(), null);
        LedgerTransactionResponse tx = query.transaction(posted.postedTransactionId());
        assertThat(tx.referenceNumber()).startsWith("MJ-");
        assertThat(tx.purpose()).isEqualTo(EntryPurpose.ADJUSTMENT);
        assertThat(tx.amount()).isEqualByComparingTo("500");
        assertThat(tx.items())
                .extracting(LedgerItemResponse::accountCode)
                .containsExactly(AccountCode.ADJUSTMENTS, AccountCode.PLATFORM_BANK);

        // Undoing it is also an entry a second person approves.
        JournalRequestResponse undo =
                journal.prepare(
                        JournalRequestInput.builder()
                                .kind(JournalKind.REVERSAL)
                                .targetTransactionId(tx.id())
                                .note("Entered twice")
                                .build());
        assertThatThrownBy(() -> journal.approve(undo.id(), null))
                .isInstanceOf(BusinessException.class);
        actAs(preparer);
        JournalRequestResponse undone = journal.approve(undo.id(), null);
        LedgerTransactionResponse reversal = query.transaction(undone.postedTransactionId());
        assertThat(reversal.relationship()).isEqualTo(TransactionRelationship.REVERSING);
        assertThat(query.transaction(tx.id()).reversedById()).isEqualTo(reversal.id());
    }

    @Test
    void anEntryProposedByAnotherScreenIsProposedOnceAndCountsTowardsWhatIsProposed() {
        UUID reservation = UUID.randomUUID();
        JournalRequestInput offline =
                JournalRequestInput.builder()
                        .kind(JournalKind.OFFLINE_SPONSORSHIP_PAYMENT)
                        .amount(new BigDecimal("150000"))
                        .currency(Currency.ETB)
                        .partyName("Acme Cement")
                        .externalReference("Recorded on reservation SR-1")
                        .operation(
                                new com.housingplatform.ledger.dto.LedgerOperationRef(
                                        com.housingplatform.ledger.domain.OperationKind.SPONSORSHIP,
                                        reservation,
                                        "SR-1",
                                        "Gold · Acme Cement"))
                        .requestKey("SPONSORSHIP_RESERVATION:" + reservation + ":OFFLINE:150000")
                        .build();
        actAs(preparer);
        UUID first = journal.propose(offline).id();
        assertThat(journal.propose(offline).id()).isEqualTo(first);
        assertThat(
                        journal.proposedTotal(
                                JournalKind.OFFLINE_SPONSORSHIP_PAYMENT,
                                com.housingplatform.ledger.domain.OperationKind.SPONSORSHIP,
                                reservation))
                .isEqualByComparingTo("150000");

        actAs(approver);
        LedgerTransactionResponse tx =
                query.transaction(journal.approve(first, null).postedTransactionId());
        assertThat(tx.type()).isEqualTo("SPONSORSHIP_RECEIVED");
        assertThat(tx.purpose()).isEqualTo(EntryPurpose.SPONSORSHIP);
        assertThat(tx.operationTitle()).isEqualTo("Gold · Acme Cement");
        assertThat(tx.payerName()).isEqualTo("Acme Cement");
    }
}
