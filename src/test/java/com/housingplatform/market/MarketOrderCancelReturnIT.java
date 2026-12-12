package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.dto.MarketDtos.ListingRequest;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.repository.ProductOrderRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.payment.chapa.ChapaClient;
import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.purchase.service.SaleCancellationSettings;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Cancelling, returning and disputing marketplace orders, and the refunds they leave owed. */
class MarketOrderCancelReturnIT extends BaseIntegrationTest {

    @Autowired MarketCategoryService categories;
    @Autowired MarketListingService listings;
    @Autowired ProductOrderService orders;
    @Autowired ProductOrderRepository orderRepository;
    @Autowired OrganizationRepository organizations;
    @Autowired SponsorshipRepository sponsorships;
    @Autowired SponsorshipApplicationRepository sponsorshipApplications;
    @Autowired SaleCancellationSettings cancellationSettings;
    @MockBean ChapaClient chapa;

    private Organization supplier;
    private final UUID buyer = UUID.randomUUID();
    private ListingResponse cement;

    @BeforeEach
    void setUp() {
        categories.seedIfMissing();
        supplier = verified("Returns Cement " + System.nanoTime());
        // Returns accepted for seven days after delivery.
        supplier.setReturnPolicy(Organization.ReturnPolicy.FINITE_WINDOW);
        supplier.setReturnWindowDays(7);
        supplier = organizations.save(supplier);
        MarketTestSupport.sponsor(sponsorships, sponsorshipApplications, supplier);
        actAs(supplier);
        ListingRequest r = new ListingRequest();
        r.setCategoryId(categories.loadBySlug("materials-cement").getId());
        r.setTitle("Returns OPC " + System.nanoTime());
        r.setPriceModel(MarketListing.PriceModel.PER_UNIT);
        r.setUnitPrice(new BigDecimal("1000"));
        r.setUnit("bag");
        r.setVatInclusive(true);
        r.setStockQty(new BigDecimal("500"));
        r.setPublish(true);
        cement = listings.create(r);
        when(chapa.isConfigured()).thenReturn(true);
        // 70% back after a three-day cooling-off period, for orders placed from here on.
        cancellationSettings.set(new BigDecimal("70"), 3);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static Organization verified(String name) {
        return Organization.builder()
                .name(name)
                .registrationNumber("REG-" + UUID.randomUUID())
                .type(Organization.OrganizationType.SUPPLIER)
                .status(Organization.OrganizationStatus.APPROVED)
                .businessRegistration("doc")
                .license("doc")
                .vatRegistration("doc")
                .tinRegistration("doc")
                .businessRegistrationNumber("1")
                .licenseNumber("2")
                .vatNumber("3")
                .tinNumber("4")
                .city("Addis Ababa")
                .build();
    }

    private void actAs(Organization org) {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(UUID.randomUUID().toString())
                        .claim("organization_id", org.getId().toString())
                        .claim("scope", "supplier")
                        .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(jwt, null, "ROLE_SUPPLIER"));
    }

    private void actAsBuyer() {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(buyer.toString())
                        .claim("scope", "customer")
                        .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(jwt, null, "ROLE_CUSTOMER"));
    }

    /** A bank-transfer order the seller accepted and confirmed as paid. */
    private ProductOrderResponse paidOrder() {
        actAsBuyer();
        ProductOrderCreate c = new ProductOrderCreate();
        c.setListingId(cement.getId());
        c.setQuantity(new BigDecimal("10"));
        c.setPaymentMethod(ProductOrder.PaymentMethod.BANK_TRANSFER);
        c.setDeliveryAddress("Bole, Addis Ababa");
        c.setDeliveryRegion("Addis Ababa");
        c.setContactPhone("+251911000000");
        c.setContactEmail("buyer@example.com");
        ProductOrderResponse placed = orders.place(c);
        actAs(supplier);
        orders.accept(placed.getId(), null);
        ProductOrderResponse paid = orders.confirmPayment(placed.getId(), "TRF-1", false);
        assertThat(paid.getStatus()).isEqualTo(ProductOrder.Status.PAID);
        return paid;
    }

    private void acceptedDaysAgo(UUID orderId, int days) {
        ProductOrder o = orderRepository.findById(orderId).orElseThrow();
        o.setAcceptedAt(LocalDateTime.now().minusDays(days));
        orderRepository.saveAndFlush(o);
    }

    @Test
    void aBuyerCancellingAPaidOrderAfterTheCoolingOffPeriodGetsThePercentageBack() {
        ProductOrderResponse paid = paidOrder();
        acceptedDaysAgo(paid.getId(), 10);
        actAsBuyer();

        CancellationOutcome preview = orders.cancellationPreview(paid.getId());
        assertThat(preview.basis()).isEqualTo(CancellationOutcome.Basis.AFTER_COOLING_OFF);
        assertThat(preview.refundPercent()).isEqualByComparingTo("70");

        ProductOrderResponse cancelled = orders.cancel(paid.getId(), "Found it cheaper");

        assertThat(cancelled.getStatus()).isEqualTo(ProductOrder.Status.CANCELLED);
        assertThat(cancelled.getCancelledBy()).isEqualTo(ProductOrder.Party.BUYER);
        assertThat(cancelled.getRefundStatus()).isEqualTo(ProductOrder.RefundStatus.PENDING);
        assertThat(cancelled.getRefundAmount())
                .isEqualByComparingTo(paid.getTotal().multiply(new BigDecimal("0.70")));
        assertThat(cancelled.getRefundAmount().add(cancelled.getRetainedAmount()))
                .isEqualByComparingTo(paid.getTotal());
        assertThat(cancelled.getActions()).contains("setRefundAccount");

        // The buyer says where to send it; an admin records that it went.
        orders.setRefundAccount(paid.getId(), "CBE 1000123456789, Abebe Kebede");
        assertThat(orders.refundsOwed())
                .extracting(ProductOrderResponse::getId)
                .contains(paid.getId());
        ProductOrderResponse refunded = orders.markRefunded(paid.getId(), "RF-778");
        assertThat(refunded.getRefundStatus()).isEqualTo(ProductOrder.RefundStatus.REFUNDED);
        assertThat(refunded.getRefundReference()).isEqualTo("RF-778");
        assertThat(orders.refundsOwed())
                .extracting(ProductOrderResponse::getId)
                .doesNotContain(paid.getId());
    }

    @Test
    void aBuyerCancellingInsideTheCoolingOffPeriodGetsEverythingBack() {
        ProductOrderResponse paid = paidOrder();
        actAsBuyer();
        ProductOrderResponse cancelled = orders.cancel(paid.getId(), "Ordered twice");
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo(paid.getTotal());
        assertThat(cancelled.getRetainedAmount()).isEqualByComparingTo("0");
    }

    @Test
    void anOrderKeepsTheTermsItWasPlacedUnderWhenTheSettingChanges() {
        ProductOrderResponse paid = paidOrder();
        acceptedDaysAgo(paid.getId(), 10);
        cancellationSettings.set(new BigDecimal("10"), 0);
        actAsBuyer();
        assertThat(orders.cancellationPreview(paid.getId()).refundPercent())
                .isEqualByComparingTo("70");
    }

    @Test
    void aSellerCancellingAPaidOrderRefundsInFullAndMustSayWhy() {
        ProductOrderResponse paid = paidOrder();
        acceptedDaysAgo(paid.getId(), 10);
        actAs(supplier);
        assertThat(orders.one(paid.getId()).getActions()).contains("sellerCancel");
        assertThatThrownBy(() -> orders.reject(paid.getId(), " "))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("reason");

        ProductOrderResponse cancelled = orders.reject(paid.getId(), "Stock damaged in storage");

        assertThat(cancelled.getStatus()).isEqualTo(ProductOrder.Status.CANCELLED);
        assertThat(cancelled.getCancelledBy()).isEqualTo(ProductOrder.Party.SELLER);
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo(paid.getTotal());
        assertThat(cancelled.getRetainedAmount()).isEqualByComparingTo("0");
        assertThat(cancelled.getRefundStatus()).isEqualTo(ProductOrder.RefundStatus.PENDING);
    }

    @Test
    void anUnpaidOrderCancelsWithNothingOwed() {
        actAsBuyer();
        ProductOrderCreate c = new ProductOrderCreate();
        c.setListingId(cement.getId());
        c.setQuantity(new BigDecimal("10"));
        c.setPaymentMethod(ProductOrder.PaymentMethod.ONLINE);
        c.setDeliveryAddress("Bole");
        c.setContactPhone("+251911000000");
        ProductOrderResponse placed = orders.place(c);
        ProductOrderResponse cancelled = orders.cancel(placed.getId(), "No longer needed");
        assertThat(cancelled.getRefundStatus()).isEqualTo(ProductOrder.RefundStatus.NONE);
        assertThat(cancelled.getRefundAmount()).isEqualByComparingTo("0");
    }

    /** Paid, dispatched and received by the buyer. */
    private ProductOrderResponse deliveredOrder() {
        ProductOrderResponse paid = paidOrder();
        actAs(supplier);
        orders.dispatch(paid.getId(), null);
        actAsBuyer();
        ProductOrderResponse delivered = orders.confirmDelivery(paid.getId(), null);
        assertThat(delivered.getStatus()).isEqualTo(ProductOrder.Status.COMPLETED);
        return delivered;
    }

    @Test
    void aDispatchedOrderCanNoLongerBeCancelledButCanBeReturnedAfterDelivery() {
        ProductOrderResponse paid = paidOrder();
        actAs(supplier);
        orders.dispatch(paid.getId(), null);
        actAsBuyer();
        assertThatThrownBy(() -> orders.cancel(paid.getId(), "too late"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("on its way");
        ProductOrderResponse delivered = orders.confirmDelivery(paid.getId(), null);
        assertThat(delivered.isReturnPermitted()).isTrue();
        assertThat(delivered.getActions()).contains("requestReturn", "openDispute");
    }

    @Test
    void aReturnGoesFromRequestToApprovalToGoodsReceivedAndThenAFullRefundIsOwed() {
        ProductOrderResponse delivered = deliveredOrder();
        actAsBuyer();
        assertThatThrownBy(() -> orders.requestReturn(delivered.getId(), " "))
                .isInstanceOf(BusinessException.class);
        ProductOrderResponse requested =
                orders.requestReturn(delivered.getId(), "Bags arrived wet");
        assertThat(requested.getReturnStatus()).isEqualTo(ProductOrder.ReturnStatus.REQUESTED);
        assertThat(requested.getRefundStatus()).isEqualTo(ProductOrder.RefundStatus.NONE);

        actAs(supplier);
        assertThat(orders.one(delivered.getId()).getActions()).contains("decideReturn");
        ProductOrderResponse approved =
                orders.decideReturn(delivered.getId(), true, "Send them back");
        assertThat(approved.getReturnStatus()).isEqualTo(ProductOrder.ReturnStatus.APPROVED);
        assertThat(approved.getActions()).contains("confirmReturnReceived");

        ProductOrderResponse received = orders.confirmReturnReceived(delivered.getId());
        assertThat(received.getReturnStatus()).isEqualTo(ProductOrder.ReturnStatus.RECEIVED);
        assertThat(received.getRefundStatus()).isEqualTo(ProductOrder.RefundStatus.PENDING);
        assertThat(received.getRefundAmount()).isEqualByComparingTo(delivered.getTotal());
    }

    @Test
    void aSellerDecliningAReturnMustSayWhyAndTheBuyerCanStillOpenADispute() {
        ProductOrderResponse delivered = deliveredOrder();
        actAsBuyer();
        orders.requestReturn(delivered.getId(), "Changed my mind");
        actAs(supplier);
        assertThatThrownBy(() -> orders.decideReturn(delivered.getId(), false, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("reason");
        ProductOrderResponse declined =
                orders.decideReturn(delivered.getId(), false, "Bags were opened and used");
        assertThat(declined.getReturnStatus()).isEqualTo(ProductOrder.ReturnStatus.DECLINED);

        actAsBuyer();
        ProductOrderResponse disputed = orders.openDispute(delivered.getId(), "Bags were sealed");
        assertThat(disputed.getDisputeStatus()).isEqualTo(ProductOrder.DisputeStatus.OPEN);
        assertThat(disputed.getDisputeOpenedBy()).isEqualTo(ProductOrder.Party.BUYER);
        assertThat(orders.openDisputes())
                .extracting(ProductOrderResponse::getId)
                .contains(delivered.getId());

        // The admin sides with the buyer for half the amount.
        BigDecimal half = delivered.getTotal().divide(new BigDecimal("2"));
        ProductOrderResponse resolved =
                orders.resolveDispute(delivered.getId(), "Half refunded by agreement", half);
        assertThat(resolved.getDisputeStatus()).isEqualTo(ProductOrder.DisputeStatus.RESOLVED);
        assertThat(resolved.getRefundStatus()).isEqualTo(ProductOrder.RefundStatus.PENDING);
        assertThat(resolved.getRefundAmount()).isEqualByComparingTo(half);
    }

    @Test
    void returnsAreRefusedOutsideTheSellersWindowAndWhenTheSellerTakesNone() {
        ProductOrderResponse delivered = deliveredOrder();
        ProductOrder o = orderRepository.findById(delivered.getId()).orElseThrow();
        o.setDeliveredAt(LocalDateTime.now().minusDays(8));
        orderRepository.saveAndFlush(o);
        actAsBuyer();
        assertThatThrownBy(() -> orders.requestReturn(delivered.getId(), "late"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("return period");
        assertThat(orders.one(delivered.getId()).getActions()).doesNotContain("requestReturn");

        ProductOrderResponse second = deliveredOrder();
        supplier.setReturnPolicy(Organization.ReturnPolicy.NOT_PERMITTED);
        organizations.saveAndFlush(supplier);
        actAsBuyer();
        assertThatThrownBy(() -> orders.requestReturn(second.getId(), "faulty"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("does not accept returns");
    }

    @Test
    void aDisputeRefundCannotExceedWhatTheBuyerPaid() {
        ProductOrderResponse delivered = deliveredOrder();
        actAsBuyer();
        orders.openDispute(delivered.getId(), "Short delivery");
        assertThatThrownBy(
                        () ->
                                orders.resolveDispute(
                                        delivered.getId(),
                                        "Refund",
                                        delivered.getTotal().add(BigDecimal.ONE)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("more than the buyer paid");
    }
}
