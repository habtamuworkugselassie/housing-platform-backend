package com.housingplatform.purchase.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.payment.PaymentGatewayFixture;
import com.housingplatform.payment.chapa.ChapaClient;
import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.dto.ChapaInitializeRequest;
import com.housingplatform.payment.dto.ChapaInitializeResult;
import com.housingplatform.payment.dto.ChapaVerifyResult;
import com.housingplatform.purchase.config.PurchaseDepositProperties;
import com.housingplatform.purchase.config.PurchaseProviderProperties;
import com.housingplatform.purchase.domain.AgreementTemplate.AgreementType;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseOrderStatus;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseType;
import com.housingplatform.purchase.domain.PurchaseAgreement;
import com.housingplatform.purchase.domain.PurchaseAgreement.AgreementStatus;
import com.housingplatform.purchase.domain.PurchaseDeposit;
import com.housingplatform.purchase.domain.PurchaseDeposit.DepositStatus;
import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.purchase.dto.DepositCheckoutResponse;
import com.housingplatform.purchase.dto.PurchaseOrderActor;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseDepositPaidEvent;
import com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository;
import com.housingplatform.purchase.repository.PurchaseDepositRepository;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PurchaseDepositServiceImplTest {

    @Mock private PurchaseDepositRepository depositRepository;
    @Mock private PropertyPurchaseOrderRepository orderRepository;
    @Mock private UserRepository userRepository;
    @Mock private ChapaClient chapa;
    @Mock private ApplicationEventPublisher eventPublisher;

    private PurchaseDepositServiceImpl service;
    private final UUID buyerId = UUID.randomUUID();
    private final PurchaseOrderActor buyer = PurchaseOrderActor.buyer(buyerId);
    private PropertyPurchaseOrder order;

    @BeforeEach
    void setUp() {
        service =
                new PurchaseDepositServiceImpl(
                        depositRepository,
                        orderRepository,
                        userRepository,
                        new DepositPolicyImpl(new PurchaseDepositProperties()),
                        PaymentGatewayFixture.over(chapa),
                        new PurchaseProviderProperties(),
                        eventPublisher);
        when(chapa.isConfigured()).thenReturn(true);
        when(depositRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        order =
                PropertyPurchaseOrder.builder()
                        .orderNumber("PPO-2026-TEST0001")
                        .propertyId(UUID.randomUUID())
                        .buyerId(buyerId)
                        .contactPhone("+251911223344")
                        .contactEmail("abebe@example.com")
                        .purchaseType(PurchaseType.CASH)
                        .status(PurchaseOrderStatus.AWAITING_PAYMENT)
                        .listedPrice(new BigDecimal("8500000.00"))
                        .currency(Currency.ETB)
                        .build();
        order.setId(UUID.randomUUID());
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
    }

    private PurchaseDeposit issued() {
        service.issueForOrder(order);
        return order.getDeposit();
    }

    private void addSignedTerms(AgreementStatus status) {
        PurchaseAgreement a =
                PurchaseAgreement.builder()
                        .purchaseOrder(order)
                        .templateId(UUID.randomUUID())
                        .type(AgreementType.RESERVATION_DEPOSIT_TERMS)
                        .templateVersion(1)
                        .sequence(2)
                        .title("Reservation Deposit Terms")
                        .content("x")
                        .contentHash("h")
                        .status(status)
                        .blocksCompletion(true)
                        .issuedAt(LocalDateTime.now())
                        .buyerUserId(buyerId)
                        .providerName("Dream Teams Trading PLC")
                        .build();
        order.getAgreements().add(a);
    }

    // ------------------------------------------------------------------ issue / gates

    @Test
    void issuesADueDepositFromThePolicy() {
        PurchaseDeposit d = issued();
        assertThat(d.getStatus()).isEqualTo(DepositStatus.DUE);
        assertThat(d.getAmount()).isEqualByComparingTo("85000.00");
        assertThat(d.getCurrency()).isEqualTo(Currency.ETB);
        assertThat(d.getDueAt()).isAfter(LocalDateTime.now().plusDays(2));
        assertThat(service.blocksCompletion(order)).isTrue();
        service.issueForOrder(order);
        assertThat(order.getDeposit()).isSameAs(d); // idempotent
    }

    @Test
    void disabledPolicyIssuesNothing() {
        PurchaseDepositProperties props = new PurchaseDepositProperties();
        props.setEnabled(false);
        PurchaseDepositServiceImpl disabled =
                new PurchaseDepositServiceImpl(
                        depositRepository,
                        orderRepository,
                        userRepository,
                        new DepositPolicyImpl(props),
                        PaymentGatewayFixture.over(chapa),
                        new PurchaseProviderProperties(),
                        eventPublisher);
        disabled.issueForOrder(order);
        assertThat(order.getDeposit()).isNull();
        assertThat(disabled.blocksCompletion(order)).isFalse();
    }

    // ------------------------------------------------------------------ checkout

    @Test
    void checkoutRequiresSignedDepositTermsAndAConfiguredProvider() {
        issued();
        addSignedTerms(AgreementStatus.PENDING_BUYER_SIGNATURE);
        assertThatThrownBy(() -> service.startCheckout(buyer, order.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("sign the reservation deposit terms");

        order.getAgreements().clear();
        when(chapa.isConfigured()).thenReturn(false);
        assertThatThrownBy(() -> service.startCheckout(buyer, order.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not configured");
    }

    @Test
    void checkoutInitialisesAHostedSessionWithTheOrderDetails() {
        issued();
        addSignedTerms(AgreementStatus.FULLY_SIGNED);
        when(chapa.initialize(any()))
                .thenReturn(new ChapaInitializeResult("https://checkout.chapa.co/x"));

        DepositCheckoutResponse r = service.startCheckout(buyer, order.getId());

        ArgumentCaptor<ChapaInitializeRequest> req =
                ArgumentCaptor.forClass(ChapaInitializeRequest.class);
        verify(chapa).initialize(req.capture());
        assertThat(req.getValue().amount()).isEqualByComparingTo("85000.00");
        assertThat(req.getValue().currency()).isEqualTo("ETB");
        assertThat(req.getValue().email()).isEqualTo("abebe@example.com");
        assertThat(req.getValue().phoneNumber()).isEqualTo("+251911223344");
        assertThat(req.getValue().txRef()).startsWith("TEST0001-D1-").hasSizeLessThanOrEqualTo(20);
        assertThat(req.getValue().returnUrl())
                .contains("/workspace/purchases/" + order.getId() + "?deposit=return");
        assertThat(r.getCheckoutUrl()).isEqualTo("https://checkout.chapa.co/x");
        PurchaseDeposit d = order.getDeposit();
        assertThat(d.getStatus()).isEqualTo(DepositStatus.PENDING);
        assertThat(d.getAttempts()).isEqualTo(1);
        assertThat(d.getTxRef()).isEqualTo(r.getTxRef());
    }

    @Test
    void aPendingCheckoutIsResumedNotDuplicated() {
        PurchaseDeposit d = issued();
        d.setStatus(DepositStatus.PENDING);
        d.setTxRef("PPO-2026-TEST0001-DEP1-AAAAAA");
        d.setCheckoutUrl("https://checkout.chapa.co/old");
        d.setAttempts(1);
        when(chapa.verify(d.getTxRef()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "pending", null, null, null, d.getTxRef(), null, null, null));

        DepositCheckoutResponse r = service.startCheckout(buyer, order.getId());
        assertThat(r.getCheckoutUrl()).isEqualTo("https://checkout.chapa.co/old");
        verify(chapa, never()).initialize(any());
    }

    @Test
    void aFailedPendingCheckoutIsRestartedWithANewReference() {
        PurchaseDeposit d = issued();
        d.setStatus(DepositStatus.PENDING);
        d.setTxRef("PPO-2026-TEST0001-DEP1-AAAAAA");
        d.setCheckoutUrl("https://checkout.chapa.co/old");
        d.setAttempts(1);
        when(chapa.verify(d.getTxRef()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "failed", null, null, null, d.getTxRef(), null, null, null));
        when(chapa.initialize(any()))
                .thenReturn(new ChapaInitializeResult("https://checkout.chapa.co/new"));

        DepositCheckoutResponse r = service.startCheckout(buyer, order.getId());
        assertThat(r.getCheckoutUrl()).isEqualTo("https://checkout.chapa.co/new");
        assertThat(d.getTxRef()).startsWith("TEST0001-D2-");
        assertThat(d.getAttempts()).isEqualTo(2);
    }

    @Test
    void settledOrClosedDepositsCannotBeCheckedOut() {
        PurchaseDeposit d = issued();
        d.setStatus(DepositStatus.PAID);
        assertThatThrownBy(() -> service.startCheckout(buyer, order.getId()))
                .hasMessageContaining("already settled");
        d.setStatus(DepositStatus.CANCELLED);
        assertThatThrownBy(() -> service.startCheckout(buyer, order.getId()))
                .hasMessageContaining("closed");
        verify(chapa, never()).initialize(any());
    }

    @Test
    void strangersCannotSeeOrPayTheDeposit() {
        issued();
        PurchaseOrderActor stranger = PurchaseOrderActor.buyer(UUID.randomUUID());
        assertThatThrownBy(() -> service.startCheckout(stranger, order.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.get(stranger, order.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------------ confirmation

    private PurchaseDeposit pending() {
        PurchaseDeposit d = issued();
        d.setStatus(DepositStatus.PENDING);
        d.setTxRef("PPO-2026-TEST0001-DEP1-AAAAAA");
        d.setAttempts(1);
        when(depositRepository.findByTxRef(d.getTxRef())).thenReturn(Optional.of(d));
        return d;
    }

    @Test
    void confirmMarksPaidFromTheVerifyApiAndPublishesAnEvent() {
        PurchaseDeposit d = pending();
        when(chapa.verify(d.getTxRef()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "success",
                                new BigDecimal("85000"),
                                "ETB",
                                "CHAPA-REF-1",
                                d.getTxRef(),
                                "card",
                                "Visa",
                                new BigDecimal("2975")));

        service.confirm(buyer, order.getId());

        assertThat(d.getStatus()).isEqualTo(DepositStatus.PAID);
        assertThat(d.getProviderReference()).isEqualTo("CHAPA-REF-1");
        assertThat(d.getPaymentMethod()).isEqualTo("card");
        assertThat(d.getPaidAt()).isNotNull();
        assertThat(service.blocksCompletion(order)).isFalse();
        verify(eventPublisher).publishEvent(any(PurchaseDepositPaidEvent.class));
    }

    @Test
    void anUnderpaymentIsRecordedAsFailure() {
        PurchaseDeposit d = pending();
        when(chapa.verify(d.getTxRef()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "success",
                                new BigDecimal("100"),
                                "ETB",
                                "R",
                                d.getTxRef(),
                                "card",
                                null,
                                null));
        service.confirm(buyer, order.getId());
        assertThat(d.getStatus()).isEqualTo(DepositStatus.FAILED);
        assertThat(d.getFailureReason()).contains("100");
        verify(eventPublisher, never()).publishEvent(any(PurchaseDepositPaidEvent.class));
    }

    @Test
    void pendingStaysPendingAndFailedIsRecorded() {
        PurchaseDeposit d = pending();
        when(chapa.verify(d.getTxRef()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "pending", null, null, null, d.getTxRef(), null, null, null));
        service.confirm(buyer, order.getId());
        assertThat(d.getStatus()).isEqualTo(DepositStatus.PENDING);

        when(chapa.verify(d.getTxRef()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "failed", null, null, null, d.getTxRef(), null, null, null));
        service.confirm(buyer, order.getId());
        assertThat(d.getStatus()).isEqualTo(DepositStatus.FAILED);
    }

    @Test
    void webhookVerifiesThroughTheApiAndIgnoresRepeats() {
        PurchaseDeposit d = pending();
        when(chapa.verify(d.getTxRef()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "success",
                                new BigDecimal("85000"),
                                "ETB",
                                "REF",
                                d.getTxRef(),
                                "card",
                                null,
                                null));

        service.handleProviderNotification(d.getTxRef());
        assertThat(d.getStatus()).isEqualTo(DepositStatus.PAID);

        service.handleProviderNotification(d.getTxRef()); // repeat
        verify(chapa).verify(d.getTxRef()); // exactly once
        assertThatThrownBy(() -> service.handleProviderNotification("unknown"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------------ closing / admin

    @Test
    void closingAnOrderCancelsAnUnpaidDepositAndFlagsAPaidOneForRefund() {
        PurchaseDeposit d = issued();
        service.onOrderClosed(order, "Order cancelled");
        assertThat(d.getStatus()).isEqualTo(DepositStatus.CANCELLED);

        d.setStatus(DepositStatus.PAID);
        service.onOrderClosed(order, "Order rejected");
        assertThat(d.getStatus()).isEqualTo(DepositStatus.REFUND_PENDING);
    }

    @Test
    void aBuyerCancellationRefundsOnlyWhatTheTermsAllowAndForfeitsWhenTheyAllowNothing() {
        PurchaseDeposit d = issued();
        d.setStatus(DepositStatus.PAID);
        java.math.BigDecimal amount = d.getAmount();
        java.math.BigDecimal refund = amount.multiply(new java.math.BigDecimal("0.70")).setScale(2);
        service.onOrderClosed(
                order,
                "Order cancelled",
                new CancellationOutcome(
                        amount,
                        refund,
                        amount.subtract(refund),
                        new java.math.BigDecimal("70"),
                        CancellationOutcome.Basis.AFTER_COOLING_OFF,
                        null));
        assertThat(d.getStatus()).isEqualTo(DepositStatus.REFUND_PENDING);
        assertThat(d.getRefundAmount()).isEqualByComparingTo(refund);
        assertThat(d.getRetainedAmount()).isEqualByComparingTo(amount.subtract(refund));

        d.setStatus(DepositStatus.PAID);
        service.onOrderClosed(
                order,
                "Order cancelled",
                new CancellationOutcome(
                        amount,
                        java.math.BigDecimal.ZERO,
                        amount,
                        java.math.BigDecimal.ZERO,
                        CancellationOutcome.Basis.AFTER_COOLING_OFF,
                        null));
        assertThat(d.getStatus()).isEqualTo(DepositStatus.FORFEITED);
        assertThat(d.getRefundAmount()).isEqualByComparingTo("0");
    }

    @Test
    void aSellerSideCloseRefundsThePaidDepositInFull() {
        PurchaseDeposit d = issued();
        d.setStatus(DepositStatus.PAID);
        service.onOrderClosed(order, "Order cancelled");
        assertThat(d.getStatus()).isEqualTo(DepositStatus.REFUND_PENDING);
        assertThat(d.getRefundAmount()).isEqualByComparingTo(d.getAmount());
        assertThat(d.getRetainedAmount()).isEqualByComparingTo("0");
    }

    @Test
    void adminCanWaiveAnUnpaidDepositAndRecordARefund() {
        PurchaseDeposit d = issued();
        UUID admin = UUID.randomUUID();
        service.waive(admin, order.getId(), "VIP buyer");
        assertThat(d.getStatus()).isEqualTo(DepositStatus.WAIVED);
        assertThat(d.getWaivedByUserId()).isEqualTo(admin);
        assertThat(service.blocksCompletion(order)).isFalse();

        d.setStatus(DepositStatus.PAID);
        assertThatThrownBy(() -> service.waive(admin, order.getId(), "x"))
                .hasMessageContaining("refund it instead");
        d.setStatus(DepositStatus.REFUND_PENDING);
        service.markRefunded(admin, order.getId(), "CHAPA-RFD-1");
        assertThat(d.getStatus()).isEqualTo(DepositStatus.REFUNDED);
        assertThat(d.getRefundReference()).isEqualTo("CHAPA-RFD-1");
    }

    @Test
    void responseExposesCheckoutUrlOnlyWhilePending() {
        PurchaseDeposit d = pending();
        d.setCheckoutUrl("https://checkout.chapa.co/x");
        assertThat(service.toResponse(order).getCheckoutUrl())
                .isEqualTo("https://checkout.chapa.co/x");
        d.setStatus(DepositStatus.PAID);
        assertThat(service.toResponse(order).getCheckoutUrl()).isNull();
        assertThat(service.toResponse(order).getCheckoutAvailable()).isTrue();
    }

    @Test
    void txRefFitsChapasTwentyCharacterLimit() {
        assertThat(PurchaseDepositServiceImpl.newTxRef("PPO-2026-3F9A1C2B", 1))
                .matches("3F9A1C2B-D1-[0-9A-F]{4}");
        assertThat(PurchaseDepositServiceImpl.newTxRef("PPO-2026-3F9A1C2B", 123))
                .hasSizeLessThanOrEqualTo(20)
                .contains("-D123-");
        assertThat(PurchaseDepositServiceImpl.newTxRef("SOME-VERY-LONG-ORDER-NUMBER-XYZ", 1))
                .hasSizeLessThanOrEqualTo(20);
    }

    @Test
    void theChosenMethodSteersChapasCheckoutAndCanBeChangedOnRetry() {
        issued();
        order.getDeposit().setPreferredMethod(PaymentChannel.TELEBIRR);
        addSignedTerms(AgreementStatus.FULLY_SIGNED);
        when(chapa.initialize(any()))
                .thenReturn(new ChapaInitializeResult("https://checkout.chapa.co/x"));

        service.startCheckout(buyer, order.getId());
        ArgumentCaptor<ChapaInitializeRequest> req =
                ArgumentCaptor.forClass(ChapaInitializeRequest.class);
        verify(chapa).initialize(req.capture());
        assertThat(req.getValue().preferredPaymentMethods()).containsExactly("telebirr");

        order.getDeposit().setStatus(DepositStatus.FAILED);
        service.startCheckout(buyer, order.getId(), PaymentChannel.CARD);
        verify(chapa, org.mockito.Mockito.times(2)).initialize(req.capture());
        assertThat(req.getValue().preferredPaymentMethods()).isEmpty();
        assertThat(order.getDeposit().getPreferredMethod()).isEqualTo(PaymentChannel.CARD);
    }

    @Test
    void quoteMatchesThePolicyAndListsTheMethods() {
        var q = service.quote(new BigDecimal("8500000.00"), Currency.ETB);
        assertThat(q.getAmount()).isEqualByComparingTo("85000.00");
        assertThat(q.getPaymentMethods()).startsWith(PaymentChannel.TELEBIRR);
    }

    @Test
    void returnUrlFallsBackToThePublicHttpsSiteWhenTheFrontendUrlIsLocal() {
        assertThat(
                        PurchaseDepositServiceImpl.returnBase(
                                "http://localhost:5173", "https://ethiobuildconnect.et/"))
                .isEqualTo("https://ethiobuildconnect.et");
        assertThat(
                        PurchaseDepositServiceImpl.returnBase(
                                "https://app.example.com/", "https://ethiobuildconnect.et"))
                .isEqualTo("https://app.example.com");
        assertThat(PurchaseDepositServiceImpl.returnBase("http://localhost:5173", ""))
                .isEqualTo("http://localhost:5173");
    }

    // ------------------------------------------------------------------ paying in USD

    private PurchaseDepositServiceImpl withRate(String etbPerUsd) {
        PurchaseDepositProperties props = new PurchaseDepositProperties();
        props.setEtbPerUsd(etbPerUsd == null ? null : new BigDecimal(etbPerUsd));
        return new PurchaseDepositServiceImpl(
                depositRepository,
                orderRepository,
                userRepository,
                new DepositPolicyImpl(props),
                PaymentGatewayFixture.over(chapa),
                new PurchaseProviderProperties(),
                eventPublisher);
    }

    @Test
    void anEtbDepositCanBePaidInUsdByCardAtTheConfiguredRate() {
        PurchaseDepositServiceImpl usd = withRate("150");
        usd.issueForOrder(order, PaymentChannel.TELEBIRR, Currency.USD);
        PurchaseDeposit d = order.getDeposit();
        assertThat(d.getCurrency()).isEqualTo(Currency.USD);
        assertThat(d.getAmount()).isEqualByComparingTo("566.67"); // 85,000 / 150
        assertThat(d.getBaseAmount()).isEqualByComparingTo("85000.00");
        assertThat(d.getBaseCurrency()).isEqualTo(Currency.ETB);
        assertThat(d.getExchangeRate()).isEqualByComparingTo("150");
        assertThat(d.getPreferredMethod()).isEqualTo(PaymentChannel.CARD);
    }

    @Test
    void usdIsRefusedWhenNoRateIsConfigured() {
        PurchaseDepositServiceImpl noRate = withRate(null);
        assertThatThrownBy(() -> noRate.issueForOrder(order, null, Currency.USD))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("USD");
        assertThat(noRate.quote(new BigDecimal("8500000.00"), Currency.ETB).getUsdAmount())
                .isNull();
    }

    @Test
    void quoteOffersUsdAndCanBeRenderedInUsd() {
        PurchaseDepositServiceImpl usd = withRate("150");
        var etb = usd.quote(new BigDecimal("8500000.00"), Currency.ETB);
        assertThat(etb.getUsdAmount()).isEqualByComparingTo("566.67");
        var inUsd = usd.quote(new BigDecimal("8500000.00"), Currency.ETB, Currency.USD);
        assertThat(inUsd.getCurrency()).isEqualTo(Currency.USD);
        assertThat(inUsd.getAmount()).isEqualByComparingTo("566.67");
        assertThat(inUsd.getPaymentMethods()).containsExactly(PaymentChannel.CARD);
        assertThat(inUsd.getBaseAmount()).isEqualByComparingTo("85000.00");
    }
}
