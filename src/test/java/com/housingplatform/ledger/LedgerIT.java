package com.housingplatform.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.domain.TransactionRelationship;
import com.housingplatform.ledger.dto.LedgerAccountResponse;
import com.housingplatform.ledger.dto.LedgerFilter;
import com.housingplatform.ledger.dto.LedgerItemResponse;
import com.housingplatform.ledger.dto.LedgerLinkRef;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerOperationResponse;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTransactionResponse;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.dto.LinkSummaryResponse;
import com.housingplatform.ledger.dto.TrialBalanceResponse;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerQueryService;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

/** The ledger's own rules: balanced items, running balances, one record per fact, reversals. */
class LedgerIT extends BaseIntegrationTest {

    @Autowired Ledger ledger;
    @Autowired LedgerQueryService query;

    private final LedgerParty buyer = LedgerParty.user(UUID.randomUUID(), "Abebe Kebede");
    private final LedgerParty seller = LedgerParty.organization(UUID.randomUUID(), "Ayat Homes");
    private final String order = "PPO-" + UUID.randomUUID().toString().substring(0, 8);
    private final UUID propertyId = UUID.randomUUID();
    private final LedgerOperationRef operation =
            new LedgerOperationRef(
                    OperationKind.PROPERTY_SALE, UUID.randomUUID(), order, "Bole 3BR");

    private LedgerPosting.LedgerPostingBuilder posting(String type, String event, String amount) {
        return LedgerPosting.builder()
                .type(type)
                .purpose(EntryPurpose.PROPERTY_RESERVATION)
                .operation(operation)
                .links(List.of(new LedgerLinkRef(LinkType.PROPERTY, propertyId, "Bole 3BR", null)))
                .idempotencyKey(order + ":" + event)
                .amount(new BigDecimal(amount))
                .currency(Currency.ETB)
                .sourceType("PROPERTY_DEPOSIT")
                .sourceId(UUID.randomUUID())
                .orderReference(order)
                .payer(buyer)
                .payee(seller);
    }

    private BigDecimal balance(AccountCode code, LedgerParty owner) {
        return query.accounts().stream()
                .filter(a -> a.accountCode() == code && a.ownerKey().equals(owner.key()))
                .map(LedgerAccountResponse::balance)
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }

    @Test
    void aPaymentIsOneTransactionWithADebitAndACreditThatMatch() {
        UUID id =
                ledger.record(
                        posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "32000")
                                .channel(MoneyChannel.GATEWAY)
                                .provider("CHAPA")
                                .externalReference("CH-1")
                                .build());

        LedgerTransactionResponse tx = query.transaction(id);
        assertThat(tx.referenceNumber()).startsWith("FR-");
        assertThat(tx.typeTitle()).isEqualTo("Payment received and held");
        assertThat(tx.items()).hasSize(2);
        LedgerItemResponse debit = tx.items().get(0);
        LedgerItemResponse credit = tx.items().get(1);
        assertThat(debit.accountCode()).isEqualTo(AccountCode.GATEWAY_CLEARING);
        assertThat(debit.debitAmount()).isEqualByComparingTo("32000");
        assertThat(debit.creditAmount()).isEqualByComparingTo("0");
        assertThat(credit.accountCode()).isEqualTo(AccountCode.CUSTOMER_FUNDS_HELD);
        assertThat(credit.creditAmount()).isEqualByComparingTo("32000");
        // The buyer's own account now holds the deposit, and the item kept that balance.
        assertThat(credit.balanceAfter()).isEqualByComparingTo("32000");
        assertThat(balance(AccountCode.CUSTOMER_FUNDS_HELD, buyer)).isEqualByComparingTo("32000");
    }

    @Test
    void theSameFactReportedTwiceIsRecordedOnce() {
        LedgerPosting p =
                posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "5000")
                        .channel(MoneyChannel.BANK_TRANSFER)
                        .build();
        UUID first = ledger.record(p);
        UUID second = ledger.record(p);

        assertThat(second).isEqualTo(first);
        assertThat(balance(AccountCode.CUSTOMER_FUNDS_HELD, buyer)).isEqualByComparingTo("5000");
        assertThat(ledger.isRecorded(order + ":RECEIVED")).isTrue();
        assertThat(ledger.isRecorded(order + ":NEVER")).isFalse();
    }

    @Test
    void aLateCancellationSplitsTheDepositIntoRefundAndRetainedShare() {
        ledger.record(
                posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "32000")
                        .channel(MoneyChannel.GATEWAY)
                        .provider("CHAPA")
                        .build());
        UUID owed =
                ledger.record(
                        posting(LedgerTypes.REFUND_OWED, "CLOSED", "32000")
                                .retainedAmount(new BigDecimal("3200"))
                                .build());
        ledger.record(
                posting(LedgerTypes.REFUND_SENT, "REFUND_SENT", "28800")
                        .channel(MoneyChannel.BANK_TRANSFER)
                        .externalReference("RF-778")
                        .build());

        assertThat(query.transaction(owed).items())
                .extracting(LedgerItemResponse::accountCode)
                .containsExactly(
                        AccountCode.CUSTOMER_FUNDS_HELD,
                        AccountCode.REFUNDS_PAYABLE,
                        AccountCode.CANCELLATION_RETAINED);
        // Nothing is held for the buyer and nothing is owed to them any more.
        assertThat(balance(AccountCode.CUSTOMER_FUNDS_HELD, buyer)).isEqualByComparingTo("0");
        assertThat(balance(AccountCode.REFUNDS_PAYABLE, buyer)).isEqualByComparingTo("0");
    }

    @Test
    void aFullRefundWritesNoZeroLineForTheRetainedShare() {
        ledger.record(
                posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "1000")
                        .channel(MoneyChannel.BANK_TRANSFER)
                        .build());
        UUID owed = ledger.record(posting(LedgerTypes.REFUND_OWED, "CLOSED", "1000").build());

        assertThat(query.transaction(owed).items()).hasSize(2);
    }

    @Test
    void aFeeIsIncomeWithItsVatSetAside() {
        UUID id =
                ledger.record(
                        posting(LedgerTypes.FEE_RECEIVED, "FEE", "1150")
                                .taxAmount(new BigDecimal("150"))
                                .channel(MoneyChannel.GATEWAY)
                                .provider("CHAPA")
                                .build());

        List<LedgerItemResponse> items = query.transaction(id).items();
        assertThat(items).hasSize(3);
        assertThat(items.get(1).accountCode()).isEqualTo(AccountCode.SERVICE_FEE_INCOME);
        assertThat(items.get(1).creditAmount()).isEqualByComparingTo("1000");
        assertThat(items.get(2).accountCode()).isEqualTo(AccountCode.VAT_PAYABLE);
        assertThat(items.get(2).creditAmount()).isEqualByComparingTo("150");
        // The fee and the tax inside the payment each carry their own purpose.
        assertThat(items.get(1).purpose()).isEqualTo(EntryPurpose.SERVICE_FEE);
        assertThat(items.get(2).purpose()).isEqualTo(EntryPurpose.VAT);
        assertThat(items.get(2).purposeTitle()).isEqualTo("VAT");

        // VAT finds the transaction, and the summary says how much is set aside.
        assertThat(
                        query.transactions(
                                        new LedgerFilter(
                                                null,
                                                null,
                                                null,
                                                EntryPurpose.VAT,
                                                null,
                                                null,
                                                null,
                                                null,
                                                buyer.id(),
                                                null,
                                                null,
                                                null,
                                                null),
                                        PageRequest.of(0, 20))
                                .getContent())
                .singleElement()
                .satisfies(t -> assertThat(t.id()).isEqualTo(id));
        assertThat(query.byPurpose())
                .anySatisfy(
                        row -> {
                            assertThat(row.purpose()).isEqualTo(EntryPurpose.VAT);
                            assertThat(row.accountCode()).isEqualTo(AccountCode.VAT_PAYABLE);
                            assertThat(row.net()).isGreaterThanOrEqualTo(new BigDecimal("150"));
                        });
    }

    @Test
    void completingASaleMovesHeldMoneyToTheSellerAndNetsWhatTheyCollectedThemselves() {
        ledger.record(
                posting(LedgerTypes.FUNDS_RECEIVED, "DEPOSIT", "32000")
                        .channel(MoneyChannel.GATEWAY)
                        .provider("CHAPA")
                        .build());
        ledger.record(
                posting(LedgerTypes.FUNDS_RECEIVED, "BALANCE", "68000")
                        .channel(MoneyChannel.DIRECT_TO_SELLER)
                        .build());
        ledger.record(
                posting(LedgerTypes.SALE_SETTLED, "SETTLED", "100000")
                        .directAmount(new BigDecimal("68000"))
                        .build());

        assertThat(balance(AccountCode.CUSTOMER_FUNDS_HELD, buyer)).isEqualByComparingTo("0");
        // The seller already has 68,000; the platform owes them the deposit it collected.
        assertThat(balance(AccountCode.SELLER_PAYABLE, seller)).isEqualByComparingTo("32000");
        assertThat(balance(AccountCode.COLLECTED_BY_SELLER, seller)).isEqualByComparingTo("0");
    }

    @Test
    void theTrialBalanceStaysEqualOnBothSides() {
        ledger.record(
                posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "32000")
                        .channel(MoneyChannel.GATEWAY)
                        .provider("CHAPA")
                        .build());
        ledger.record(
                posting(LedgerTypes.REFUND_OWED, "CLOSED", "32000")
                        .retainedAmount(new BigDecimal("3200"))
                        .build());

        TrialBalanceResponse etb =
                query.trialBalance().stream()
                        .filter(t -> t.currency() == Currency.ETB)
                        .findFirst()
                        .orElseThrow();
        assertThat(etb.balanced()).isTrue();
        assertThat(etb.totalDebit()).isEqualByComparingTo(etb.totalCredit());
    }

    @Test
    void aReversalMirrorsTheItemsAndATransactionIsReversedOnce() {
        UUID id =
                ledger.record(
                        posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "700")
                                .channel(MoneyChannel.BANK_TRANSFER)
                                .build());
        UUID reversalId = ledger.reverse(id, "Recorded against the wrong order");

        LedgerTransactionResponse reversal = query.transaction(reversalId);
        assertThat(reversal.referenceNumber()).startsWith("RV-");
        assertThat(reversal.relationship()).isEqualTo(TransactionRelationship.REVERSING);
        assertThat(reversal.relatedTransactionId()).isEqualTo(id);
        assertThat(reversal.items().get(0).creditAmount()).isEqualByComparingTo("700");
        assertThat(reversal.items().get(1).debitAmount()).isEqualByComparingTo("700");
        assertThat(query.transaction(id).reversedById()).isEqualTo(reversalId);
        assertThat(balance(AccountCode.CUSTOMER_FUNDS_HELD, buyer)).isEqualByComparingTo("0");

        assertThatThrownBy(() -> ledger.reverse(id, "again"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already reversed");
        assertThatThrownBy(() -> ledger.reverse(reversalId, "undo the undo"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void anUnknownTypeOrAZeroAmountIsNotRecorded() {
        assertThat(ledger.record(posting(LedgerTypes.FUNDS_RECEIVED, "ZERO", "0").build()))
                .isNull();
        assertThatThrownBy(() -> ledger.record(posting("NO_SUCH_TYPE", "X", "10").build()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void historyIsFoundByOrderNumberPartyAndAccount() {
        ledger.record(
                posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "900")
                        .channel(MoneyChannel.GATEWAY)
                        .provider("CHAPA")
                        .build());
        ledger.record(posting(LedgerTypes.REFUND_OWED, "CLOSED", "900").build());
        PageRequest page = PageRequest.of(0, 20);

        assertThat(query.transactions(filter(order, null, null), page).getTotalElements())
                .isEqualTo(2);
        assertThat(query.transactions(filter(null, buyer.id(), null), page).getTotalElements())
                .isEqualTo(2);
        assertThat(
                        query.transactions(filter(order, null, AccountCode.REFUNDS_PAYABLE), page)
                                .getContent())
                .singleElement()
                .satisfies(t -> assertThat(t.type()).isEqualTo(LedgerTypes.REFUND_OWED));
        assertThat(query.transactions(filter("nothing-like-this", null, null), page)).isEmpty();

        UUID held =
                query.accounts().stream()
                        .filter(
                                a ->
                                        a.accountCode() == AccountCode.CUSTOMER_FUNDS_HELD
                                                && a.ownerKey().equals(buyer.key()))
                        .findFirst()
                        .orElseThrow()
                        .id();
        assertThat(query.statement(held, page).getContent())
                .hasSize(2)
                .allSatisfy(i -> assertThat(i.orderReference()).isEqualTo(order));
    }

    @Test
    void everyTransactionOfASaleIsFoundTogetherAndByTheRecordItConcerns() {
        ledger.record(
                posting(LedgerTypes.FUNDS_RECEIVED, "RECEIVED", "32000")
                        .channel(MoneyChannel.GATEWAY)
                        .provider("CHAPA")
                        .build());
        UUID owed =
                ledger.record(
                        posting(LedgerTypes.REFUND_OWED, "CLOSED", "32000")
                                .retainedAmount(new BigDecimal("3200"))
                                .build());

        LedgerTransactionResponse tx = query.transaction(owed);
        assertThat(tx.operationKind()).isEqualTo(OperationKind.PROPERTY_SALE);
        assertThat(tx.operationTitle()).isEqualTo("Bole 3BR");
        // Linked once, although two postings named the property.
        assertThat(tx.links())
                .singleElement()
                .satisfies(
                        l -> {
                            assertThat(l.type()).isEqualTo(LinkType.PROPERTY);
                            assertThat(l.refId()).isEqualTo(propertyId);
                            assertThat(l.label()).isEqualTo("Bole 3BR");
                        });

        LedgerOperationResponse sale = query.operation(tx.operationId());
        assertThat(sale.reference()).isEqualTo(order);
        assertThat(sale.buyerName()).isEqualTo("Abebe Kebede");
        assertThat(sale.transactions())
                .extracting(LedgerTransactionResponse::type)
                .containsExactly(LedgerTypes.FUNDS_RECEIVED, LedgerTypes.REFUND_OWED);

        // Everything about the property: its sales and what was posted for them.
        LinkSummaryResponse money = query.linkSummary(LinkType.PROPERTY, propertyId);
        assertThat(money.label()).isEqualTo("Bole 3BR");
        assertThat(money.operations()).hasSize(1);
        assertThat(money.totals())
                .anySatisfy(
                        row -> {
                            assertThat(row.purpose()).isEqualTo(EntryPurpose.CANCELLATION_RETAINED);
                            assertThat(row.net()).isEqualByComparingTo("3200");
                        });
        assertThat(
                        query.transactions(
                                        new LedgerFilter(
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                LinkType.PROPERTY,
                                                propertyId,
                                                null),
                                        PageRequest.of(0, 20))
                                .getTotalElements())
                .isEqualTo(2);
        assertThat(query.linkSummary(LinkType.PROPERTY, UUID.randomUUID()).operations()).isEmpty();
    }

    @Test
    void aCommitmentIsKeptApartFromMoneyInTheTrialBalance() {
        ledger.record(posting(LedgerTypes.DEPOSIT_WAIVED, "WAIVED", "32000").build());

        TrialBalanceResponse etb =
                query.trialBalance().stream()
                        .filter(t -> t.currency() == Currency.ETB)
                        .findFirst()
                        .orElseThrow();
        assertThat(etb.memoRows())
                .extracting(TrialBalanceResponse.Row::accountCode)
                .contains(AccountCode.COMMITMENTS, AccountCode.COMMITMENTS_CONTRA);
        assertThat(etb.rows())
                .extracting(TrialBalanceResponse.Row::accountCode)
                .doesNotContain(AccountCode.COMMITMENTS, AccountCode.COMMITMENTS_CONTRA);
        assertThat(etb.balanced()).isTrue();
    }

    @Test
    void theBankFinancedShareCountsAsCollectedByTheSellerAndSettlesWithTheSale() {
        ledger.record(
                posting(LedgerTypes.FINANCED_BY_BANK, "FINANCED", "2000000")
                        .purpose(EntryPurpose.LOAN)
                        .build());
        ledger.record(
                posting(LedgerTypes.SALE_SETTLED, "SETTLED", "2000000")
                        .directAmount(new BigDecimal("2000000"))
                        .build());

        assertThat(balance(AccountCode.CUSTOMER_FUNDS_HELD, buyer)).isEqualByComparingTo("0");
        // The bank paid the seller: the platform owes them nothing for that part.
        assertThat(balance(AccountCode.SELLER_PAYABLE, seller)).isEqualByComparingTo("0");
        assertThat(balance(AccountCode.COLLECTED_BY_SELLER, seller)).isEqualByComparingTo("0");
    }

    private static LedgerFilter filter(String q, UUID party, AccountCode code) {
        return new LedgerFilter(
                null, null, null, null, null, null, null, code, party, null, null, null, q);
    }
}
