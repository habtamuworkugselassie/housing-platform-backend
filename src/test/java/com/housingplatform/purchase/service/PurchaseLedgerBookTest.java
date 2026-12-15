package com.housingplatform.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseOrderStatus;
import com.housingplatform.purchase.domain.PurchaseBalancePayment;
import com.housingplatform.purchase.domain.PurchaseBalancePayment.Channel;
import com.housingplatform.purchase.domain.PurchaseBalancePayment.Purpose;
import com.housingplatform.purchase.domain.PurchaseBalancePayment.Status;
import com.housingplatform.purchase.domain.PurchaseDeposit;
import com.housingplatform.purchase.domain.PurchaseDeposit.DepositStatus;
import com.housingplatform.purchase.repository.PurchaseBalancePaymentRepository;
import com.housingplatform.purchase.service.impl.PurchaseLedgerBookImpl;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** What a property order's money becomes in the ledger, state by state. */
class PurchaseLedgerBookTest {

    private final Ledger ledger = mock(Ledger.class);
    private final PurchaseBalancePaymentRepository payments =
            mock(PurchaseBalancePaymentRepository.class);
    private final com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository orders =
            mock(com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository.class);
    private final com.housingplatform.property.repository.PropertyRepository properties =
            mock(com.housingplatform.property.repository.PropertyRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final OrganizationRepository organizations = mock(OrganizationRepository.class);
    private final PurchaseLedgerBookImpl book =
            new PurchaseLedgerBookImpl(ledger, payments, orders, properties, users, organizations);

    private PropertyPurchaseOrder order;

    @BeforeEach
    void setUp() {
        order =
                PropertyPurchaseOrder.builder()
                        .id(UUID.randomUUID())
                        .orderNumber("PPO-2026-TEST")
                        .buyerId(UUID.randomUUID())
                        .propertyId(UUID.randomUUID())
                        .listedPrice(new BigDecimal("3200000"))
                        .realEstateCompanyId(UUID.randomUUID())
                        .contactPhone("+251911000000")
                        .currency(Currency.ETB)
                        .status(PurchaseOrderStatus.AWAITING_PAYMENT)
                        .feeMarkupAmount(new BigDecimal("1000"))
                        .feeVatAmount(new BigDecimal("150"))
                        .build();
        when(users.findById(any())).thenReturn(Optional.empty());
        when(properties.findById(any())).thenReturn(Optional.empty());
        when(organizations.findById(any())).thenReturn(Optional.empty());
        when(payments.findByPurchaseOrderIdOrderByCreatedAtAsc(any())).thenReturn(List.of());
    }

    private PurchaseDeposit deposit(DepositStatus status) {
        PurchaseDeposit d =
                PurchaseDeposit.builder()
                        .id(UUID.randomUUID())
                        .purchaseOrder(order)
                        .amount(new BigDecimal("32000"))
                        .currency(Currency.ETB)
                        .status(status)
                        .paymentProvider(PaymentProvider.CHAPA)
                        .build();
        order.setDeposit(d);
        return d;
    }

    private PurchaseBalancePayment payment(
            Channel channel, Purpose purpose, Status status, String amount) {
        return PurchaseBalancePayment.builder()
                .id(UUID.randomUUID())
                .purchaseOrder(order)
                .channel(channel)
                .purpose(purpose)
                .status(status)
                .amount(new BigDecimal(amount))
                .currency(Currency.ETB)
                .paymentProvider(PaymentProvider.CHAPA)
                .build();
    }

    private List<LedgerPosting> recorded() {
        ArgumentCaptor<LedgerPosting> captor = ArgumentCaptor.forClass(LedgerPosting.class);
        verify(ledger, Mockito.atLeast(0)).record(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void anUnpaidDepositRecordsNothing() {
        deposit(DepositStatus.DUE);
        book.sync(order);
        assertThat(recorded()).isEmpty();
    }

    @Test
    void aPaidDepositIsMoneyHeldReceivedThroughTheProvider() {
        PurchaseDeposit d = deposit(DepositStatus.PAID);
        book.sync(order);

        assertThat(recorded())
                .singleElement()
                .satisfies(
                        p -> {
                            assertThat(p.type()).isEqualTo(LedgerTypes.FUNDS_RECEIVED);
                            assertThat(p.purpose())
                                    .isEqualTo(
                                            com.housingplatform.ledger.domain.EntryPurpose
                                                    .PROPERTY_RESERVATION);
                            assertThat(p.idempotencyKey())
                                    .isEqualTo("PROPERTY_DEPOSIT:" + d.getId() + ":RECEIVED");
                            assertThat(p.amount()).isEqualByComparingTo("32000");
                            assertThat(p.channel()).isEqualTo(MoneyChannel.GATEWAY);
                            assertThat(p.provider()).isEqualTo("CHAPA");
                            assertThat(p.orderReference()).isEqualTo("PPO-2026-TEST");
                            assertThat(p.payer().id()).isEqualTo(order.getBuyerId());
                        });
    }

    @Test
    void aDepositRefundedInPartRecordsReceiptThenReleaseThenTheRefund() {
        PurchaseDeposit d = deposit(DepositStatus.REFUNDED);
        d.setRefundAmount(new BigDecimal("28800"));
        d.setRetainedAmount(new BigDecimal("3200"));
        d.setRefundReference("RF-1");
        book.sync(order);

        List<LedgerPosting> all = recorded();
        assertThat(all)
                .extracting(LedgerPosting::type)
                .containsExactly(
                        LedgerTypes.FUNDS_RECEIVED,
                        LedgerTypes.REFUND_OWED,
                        LedgerTypes.REFUND_SENT);
        assertThat(all.get(1).amount()).isEqualByComparingTo("32000");
        assertThat(all.get(1).retainedAmount()).isEqualByComparingTo("3200");
        assertThat(all.get(2).amount()).isEqualByComparingTo("28800");
        assertThat(all.get(2).externalReference()).isEqualTo("RF-1");
    }

    @Test
    void aForfeitedDepositIsKeptInFull() {
        deposit(DepositStatus.FORFEITED);
        book.sync(order);

        List<LedgerPosting> all = recorded();
        assertThat(all).hasSize(2);
        assertThat(all.get(1).retainedAmount()).isEqualByComparingTo("32000");
    }

    @Test
    void aFeePaymentIsIncomeWithTheVatShareOfTheOrdersFee() {
        when(payments.findByPurchaseOrderIdOrderByCreatedAtAsc(order.getId()))
                .thenReturn(List.of(payment(Channel.ONLINE, Purpose.FEES, Status.PAID, "1150")));
        book.sync(order);

        assertThat(recorded())
                .singleElement()
                .satisfies(
                        p -> {
                            assertThat(p.type()).isEqualTo(LedgerTypes.FEE_RECEIVED);
                            assertThat(p.purpose())
                                    .isEqualTo(
                                            com.housingplatform.ledger.domain.EntryPurpose
                                                    .SERVICE_FEE);
                            assertThat(p.taxAmount()).isEqualByComparingTo("150");
                        });
    }

    @Test
    void aPaymentTheSellerRecordedIsMoneyCollectedByTheSeller() {
        when(payments.findByPurchaseOrderIdOrderByCreatedAtAsc(order.getId()))
                .thenReturn(
                        List.of(payment(Channel.RECORDED, Purpose.BALANCE, Status.PAID, "500000")));
        book.sync(order);

        assertThat(recorded())
                .singleElement()
                .satisfies(
                        p -> {
                            assertThat(p.channel()).isEqualTo(MoneyChannel.DIRECT_TO_SELLER);
                            assertThat(p.purpose())
                                    .isEqualTo(
                                            com.housingplatform.ledger.domain.EntryPurpose
                                                    .PROPERTY_PURCHASE);
                        });
    }

    @Test
    void aCompletedSaleSettlesTheDepositAndTheBalanceAndSaysWhatTheSellerCollected() {
        deposit(DepositStatus.PAID);
        order.setStatus(PurchaseOrderStatus.COMPLETED);
        when(payments.findByPurchaseOrderIdOrderByCreatedAtAsc(order.getId()))
                .thenReturn(
                        List.of(
                                payment(Channel.RECORDED, Purpose.BALANCE, Status.PAID, "68000"),
                                payment(Channel.ONLINE, Purpose.FEES, Status.PAID, "1150"),
                                payment(
                                        Channel.BANK_TRANSFER,
                                        Purpose.BALANCE,
                                        Status.REJECTED,
                                        "999")));
        book.sync(order);

        List<LedgerPosting> settled =
                recorded().stream().filter(p -> p.type().equals(LedgerTypes.SALE_SETTLED)).toList();
        // The deposit and the balance each settle under their own purpose; the fee and the
        // rejected transfer are not part of the sale's proceeds.
        assertThat(settled).hasSize(2);
        assertThat(settled.get(0).purpose())
                .isEqualTo(com.housingplatform.ledger.domain.EntryPurpose.PROPERTY_RESERVATION);
        assertThat(settled.get(0).amount()).isEqualByComparingTo("32000");
        assertThat(settled.get(1).purpose())
                .isEqualTo(com.housingplatform.ledger.domain.EntryPurpose.PROPERTY_PURCHASE);
        assertThat(settled.get(1).amount()).isEqualByComparingTo("68000");
        assertThat(settled.get(1).directAmount()).isEqualByComparingTo("68000");
        assertThat(settled.get(1).idempotencyKey())
                .isEqualTo("PROPERTY_SALE:" + order.getId() + ":SETTLED:PROPERTY_PURCHASE:ETB");
    }

    @Test
    void aTransferIsRecordedWhereTheBuyerSaidItWent() {
        deposit(DepositStatus.PAID);
        PurchaseBalancePayment unsaid =
                payment(Channel.BANK_TRANSFER, Purpose.BALANCE, Status.PAID, "100000");
        PurchaseBalancePayment toSeller =
                payment(Channel.BANK_TRANSFER, Purpose.BALANCE, Status.PAID, "200000");
        toSeller.setPaidTo(com.housingplatform.shared.domain.TransferRecipient.SELLER);
        PurchaseBalancePayment toPlatform =
                payment(Channel.BANK_TRANSFER, Purpose.BALANCE, Status.PAID, "300000");
        toPlatform.setPaidTo(com.housingplatform.shared.domain.TransferRecipient.PLATFORM);
        when(payments.findByPurchaseOrderIdOrderByCreatedAtAsc(order.getId()))
                .thenReturn(List.of(unsaid, toSeller, toPlatform));
        book.sync(order);

        java.util.function.Function<PurchaseBalancePayment, LedgerPosting> received =
                payment ->
                        recorded().stream()
                                .filter(
                                        p ->
                                                p.type().equals(LedgerTypes.FUNDS_RECEIVED)
                                                        && payment.getId().equals(p.sourceId()))
                                .findFirst()
                                .orElseThrow();
        // Not said is the seller: the platform never held this money.
        assertThat(received.apply(unsaid).channel())
                .isEqualTo(com.housingplatform.ledger.domain.MoneyChannel.DIRECT_TO_SELLER);
        assertThat(received.apply(toSeller).channel())
                .isEqualTo(com.housingplatform.ledger.domain.MoneyChannel.DIRECT_TO_SELLER);
        assertThat(received.apply(toPlatform).channel())
                .isEqualTo(com.housingplatform.ledger.domain.MoneyChannel.BANK_TRANSFER);
    }

    @Test
    void theBankFinancedShareIsPaidByTheBankToTheSellerAndSettlesWithTheSale() {
        deposit(DepositStatus.PAID);
        order.setStatus(PurchaseOrderStatus.COMPLETED);
        order.setPurchaseType(PropertyPurchaseOrder.PurchaseType.BANK_FINANCED);
        UUID loan = UUID.randomUUID();
        order.setFinancing(
                com.housingplatform.purchase.domain.PurchaseOrderFinancing.builder()
                        .purchaseOrder(order)
                        .loanApplicationId(loan)
                        .financedAmount(new BigDecimal("2500000"))
                        .approvedAmount(new BigDecimal("2000000"))
                        .build());
        PurchaseBalancePayment toPlatform =
                payment(Channel.BANK_TRANSFER, Purpose.BALANCE, Status.PAID, "1168000");
        toPlatform.setPaidTo(com.housingplatform.shared.domain.TransferRecipient.PLATFORM);
        when(payments.findByPurchaseOrderIdOrderByCreatedAtAsc(order.getId()))
                .thenReturn(List.of(toPlatform));
        book.sync(order);

        List<LedgerPosting> all = recorded();
        LedgerPosting financed =
                all.stream()
                        .filter(p -> p.type().equals(LedgerTypes.FINANCED_BY_BANK))
                        .findFirst()
                        .orElseThrow();
        // What the bank approved, not what was asked for.
        assertThat(financed.amount()).isEqualByComparingTo("2000000");
        assertThat(financed.sourceId()).isEqualTo(loan);
        assertThat(financed.links())
                .extracting(l -> l.type())
                .contains(
                        com.housingplatform.ledger.domain.LinkType.PROPERTY,
                        com.housingplatform.ledger.domain.LinkType.LOAN_APPLICATION);
        // The purchase settles for the transfer plus the bank's part; the bank's part is the
        // seller's already.
        LedgerPosting purchase =
                all.stream()
                        .filter(
                                p ->
                                        p.type().equals(LedgerTypes.SALE_SETTLED)
                                                && p.purpose()
                                                        == com.housingplatform.ledger.domain
                                                                .EntryPurpose.PROPERTY_PURCHASE)
                        .findFirst()
                        .orElseThrow();
        assertThat(purchase.amount()).isEqualByComparingTo("3168000");
        assertThat(purchase.directAmount()).isEqualByComparingTo("2000000");
    }

    @Test
    void aWaivedDepositIsAMemoAndNotMoney() {
        PurchaseDeposit d = deposit(DepositStatus.WAIVED);
        d.setWaiveReason("Staff purchase");
        book.sync(order);

        assertThat(recorded())
                .singleElement()
                .satisfies(
                        p -> {
                            assertThat(p.type()).isEqualTo(LedgerTypes.DEPOSIT_WAIVED);
                            assertThat(p.amount()).isEqualByComparingTo("32000");
                            assertThat(p.description()).contains("Staff purchase");
                        });
    }
}
