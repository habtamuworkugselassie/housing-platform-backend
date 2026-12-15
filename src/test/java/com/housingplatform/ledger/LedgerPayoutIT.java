package com.housingplatform.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.dto.JournalRequestResponse;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.dto.PayableResponse;
import com.housingplatform.ledger.dto.PayoutAccountInput;
import com.housingplatform.ledger.dto.PayoutRequestInput;
import com.housingplatform.ledger.dto.SellerPayoutsResponse;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerJournalService;
import com.housingplatform.ledger.service.LedgerPayoutService;
import com.housingplatform.ledger.service.PayoutAccounts;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Paying sellers: what is owed comes from the ledger, and a payout cannot exceed it. */
class LedgerPayoutIT extends BaseIntegrationTest {

    @Autowired Ledger ledger;
    @Autowired LedgerPayoutService payouts;
    @Autowired LedgerJournalService journal;
    @Autowired PayoutAccounts payoutAccounts;

    private final UUID preparer = UUID.randomUUID();
    private final UUID approver = UUID.randomUUID();
    private final LedgerParty buyer = LedgerParty.user(UUID.randomUUID(), "Abebe");
    private final LedgerParty seller =
            LedgerParty.organization(UUID.randomUUID(), "Derba Supplies " + UUID.randomUUID());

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

    /** A completed sale of 10,000 with a fee of 500, paid the way given. */
    private void completedSale(MoneyChannel channel) {
        String order = "MO-" + UUID.randomUUID().toString().substring(0, 8);
        LedgerPosting.LedgerPostingBuilder base =
                LedgerPosting.builder()
                        .purpose(EntryPurpose.MARKET_ORDER)
                        .operation(
                                new LedgerOperationRef(
                                        OperationKind.MARKET_ORDER,
                                        UUID.randomUUID(),
                                        order,
                                        "Cement"))
                        .currency(Currency.ETB)
                        .sourceType("MARKET_ORDER")
                        .sourceId(UUID.randomUUID())
                        .orderReference(order)
                        .payer(buyer)
                        .payee(seller);
        ledger.record(
                base.type(LedgerTypes.FUNDS_RECEIVED)
                        .idempotencyKey(order + ":RECEIVED")
                        .amount(new BigDecimal("10000"))
                        .channel(channel)
                        .build());
        ledger.record(
                base.type(LedgerTypes.SALE_SETTLED)
                        .idempotencyKey(order + ":SETTLED")
                        .amount(new BigDecimal("10000"))
                        .feeAmount(new BigDecimal("500"))
                        .taxAmount(new BigDecimal("65"))
                        .directAmount(
                                channel == MoneyChannel.DIRECT_TO_SELLER
                                        ? new BigDecimal("10000")
                                        : null)
                        .channel(null)
                        .build());
    }

    private PayableResponse payable() {
        return payouts.payables().stream()
                .filter(p -> p.ownerId().equals(seller.id()))
                .findFirst()
                .orElseThrow();
    }

    private PayoutRequestInput payout(String amount) {
        return new PayoutRequestInput(
                seller.id(), Currency.ETB, new BigDecimal(amount), "FT-" + amount, null, null);
    }

    @Test
    void aSellerIsPaidWhatTheLedgerOwesThemAndNoMore() {
        completedSale(MoneyChannel.BANK_TRANSFER);
        assertThat(payable().owed()).isEqualByComparingTo("9500");
        assertThat(payable().available()).isEqualByComparingTo("9500");
        assertThat(payable().ownerName()).isEqualTo(seller.name());

        actAs(preparer);
        assertThatThrownBy(() -> payouts.prepare(payout("9500.01")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("At most 9500");

        JournalRequestResponse first = payouts.prepare(payout("6000"));
        assertThat(first.status()).isEqualTo(JournalStatus.PENDING);
        // Still owed in full until approved, but only the rest can be prepared.
        assertThat(payable().owed()).isEqualByComparingTo("9500");
        assertThat(payable().awaitingApproval()).isEqualByComparingTo("6000");
        assertThat(payable().available()).isEqualByComparingTo("3500");
        assertThatThrownBy(() -> payouts.prepare(payout("4000")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("At most 3500");

        // The person who prepared it cannot approve it.
        assertThatThrownBy(() -> journal.approve(first.id(), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("second person");
        actAs(approver);
        journal.approve(first.id(), "Seen on the bank statement");

        assertThat(payable().owed()).isEqualByComparingTo("3500");
        assertThat(payable().awaitingApproval()).isEqualByComparingTo("0");
        assertThat(payable().lastPayoutAmount()).isEqualByComparingTo("6000");

        SellerPayoutsResponse mine = payouts.mine(seller.id());
        assertThat(mine.balances()).hasSize(1);
        assertThat(mine.balances().get(0).owed()).isEqualByComparingTo("3500");
        assertThat(mine.balances().get(0).paidOut()).isEqualByComparingTo("6000");
        assertThat(mine.lines())
                .extracting(SellerPayoutsResponse.Line::type)
                .containsExactlyInAnyOrder(LedgerTypes.SALE_SETTLED, LedgerTypes.SELLER_PAYOUT);
        SellerPayoutsResponse.Line paid =
                mine.lines().stream()
                        .filter(l -> l.type().equals(LedgerTypes.SELLER_PAYOUT))
                        .findFirst()
                        .orElseThrow();
        assertThat(paid.taken()).isEqualByComparingTo("6000");
        assertThat(paid.externalReference()).isEqualTo("FT-6000");
    }

    @Test
    void aPayoutIsRefusedAtApprovalWhenLessIsOwedByThen() {
        completedSale(MoneyChannel.BANK_TRANSFER);
        actAs(preparer);
        JournalRequestResponse prepared = payouts.prepare(payout("9500"));
        // A refund on the completed sale is taken out of what the seller is owed.
        ledger.record(
                LedgerPosting.builder()
                        .type(LedgerTypes.REFUND_OWED_BY_SELLER)
                        .purpose(EntryPurpose.MARKET_ORDER)
                        .operation(LedgerOperationRef.finance("Refunds " + seller.name()))
                        .idempotencyKey("REFUND:" + UUID.randomUUID())
                        .amount(new BigDecimal("2000"))
                        .currency(Currency.ETB)
                        .sourceType("MARKET_ORDER")
                        .sourceId(UUID.randomUUID())
                        .payer(buyer)
                        .payee(seller)
                        .build());
        actAs(approver);
        assertThatThrownBy(() -> journal.approve(prepared.id(), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("now owed 7500");
    }

    @Test
    void aSellerWhoCollectedTheSaleThemselvesOwesThePlatformItsFee() {
        completedSale(MoneyChannel.DIRECT_TO_SELLER);
        assertThat(payable().owed()).isEqualByComparingTo("-500");
        assertThat(payable().available()).isEqualByComparingTo("0");
        actAs(preparer);
        assertThatThrownBy(() -> payouts.prepare(payout("1")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("At most 0");
    }

    @Test
    void moneyTheSellerHoldsForAnOpenSaleIsNotOwedToThem() {
        completedSale(MoneyChannel.BANK_TRANSFER);
        // A second order paid straight to the seller and not yet completed.
        ledger.record(
                LedgerPosting.builder()
                        .type(LedgerTypes.FUNDS_RECEIVED)
                        .purpose(EntryPurpose.MARKET_ORDER)
                        .operation(
                                new LedgerOperationRef(
                                        OperationKind.MARKET_ORDER,
                                        UUID.randomUUID(),
                                        "MO-OPEN",
                                        "Rebar"))
                        .idempotencyKey("OPEN:" + UUID.randomUUID())
                        .amount(new BigDecimal("4000"))
                        .currency(Currency.ETB)
                        .channel(MoneyChannel.DIRECT_TO_SELLER)
                        .sourceType("MARKET_ORDER")
                        .sourceId(UUID.randomUUID())
                        .payer(buyer)
                        .payee(seller)
                        .build());
        assertThat(payable().heldBySeller()).isEqualByComparingTo("4000");
        assertThat(payable().owed()).isEqualByComparingTo("5500");
    }

    @Test
    void aSellerSaysWhereTheyArePaid() {
        assertThat(payoutAccounts.ofOrganization(seller.id())).isEmpty();
        actAs(preparer);
        payouts.saveAccount(
                seller.id(),
                new PayoutAccountInput(" Commercial Bank of Ethiopia ", "Derba", "1000123", null));
        payouts.saveAccount(
                seller.id(), new PayoutAccountInput("Awash Bank", "Derba", "0133", "Bole"));
        var account = payoutAccounts.ofOrganization(seller.id()).orElseThrow();
        assertThat(account.bankName()).isEqualTo("Awash Bank");
        assertThat(account.accountNumber()).isEqualTo("0133");
        assertThat(account.updatedAt()).isNotNull();

        completedSale(MoneyChannel.BANK_TRANSFER);
        assertThat(payable().account().accountNumber()).isEqualTo("0133");
        assertThat(payouts.mine(seller.id()).account().bankName()).isEqualTo("Awash Bank");
    }
}
