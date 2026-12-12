package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.Quote;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.dto.MarketDtos.ListingRequest;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.MarketQuoteService;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.payment.chapa.ChapaClient;
import com.housingplatform.payment.dto.ChapaInitializeResult;
import com.housingplatform.payment.dto.ChapaVerifyResult;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Product orders paid online and by transfer, and the request-for-quote cycle. */
class MarketOrderIT extends BaseIntegrationTest {

    @Autowired MarketCategoryService categories;
    @Autowired MarketListingService listings;
    @Autowired ProductOrderService orders;
    @Autowired MarketQuoteService quotes;
    @Autowired OrganizationRepository organizations;
    @Autowired SponsorshipRepository sponsorships;
    @Autowired SponsorshipApplicationRepository sponsorshipApplications;
    @MockBean ChapaClient chapa;

    private Organization supplier;
    private Organization other;
    private final UUID buyer = UUID.randomUUID();
    private ListingResponse cement;

    @BeforeEach
    void setUp() {
        categories.seedIfMissing();
        supplier = organizations.save(verified("Derba Cement Distributors"));
        MarketTestSupport.sponsor(sponsorships, sponsorshipApplications, supplier);
        other = organizations.save(verified("Other Supplies"));
        actAs(supplier);
        ListingRequest r = new ListingRequest();
        r.setCategoryId(categories.loadBySlug("materials-cement").getId());
        r.setTitle("Derba OPC 42.5N");
        r.setPriceModel(MarketListing.PriceModel.PER_UNIT);
        r.setUnitPrice(new BigDecimal("1150"));
        r.setUnit("bag");
        r.setVatInclusive(true);
        r.setStockQty(new BigDecimal("500"));
        r.setMinOrderQty(new BigDecimal("5"));
        r.setAttributes(Map.of("grade", "42.5N"));
        r.setPublish(true);
        cement = listings.create(r);
        assertThat(cement.getStatus()).isEqualTo(MarketListing.Status.PUBLISHED);
        when(chapa.isConfigured()).thenReturn(true);
        when(chapa.initialize(any()))
                .thenReturn(new ChapaInitializeResult("https://checkout.chapa.co/x"));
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

    private ProductOrderCreate order(ProductOrder.PaymentMethod method, BigDecimal qty) {
        ProductOrderCreate c = new ProductOrderCreate();
        c.setListingId(cement.getId());
        c.setQuantity(qty);
        c.setPaymentMethod(method);
        c.setDeliveryAddress("Bole, Addis Ababa");
        c.setDeliveryRegion("Addis Ababa");
        c.setContactPhone("+251911000000");
        c.setContactEmail("buyer@example.com");
        return c;
    }

    @Test
    void onlineOrderGoesPlacedAcceptedPaidDispatchedCompleted() {
        actAsBuyer();
        assertThatThrownBy(
                        () ->
                                orders.place(
                                        order(
                                                ProductOrder.PaymentMethod.ONLINE,
                                                new BigDecimal("2"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Minimum order");
        ProductOrderResponse o =
                orders.place(order(ProductOrder.PaymentMethod.ONLINE, new BigDecimal("10")));
        assertThat(o.getOrderNumber()).startsWith("PO-");
        assertThat(o.getStatus()).isEqualTo(ProductOrder.Status.PLACED);
        assertThat(o.getSubtotal()).isEqualByComparingTo("11500.00");
        assertThat(o.getTotal()).isEqualByComparingTo("11500.00");
        assertThat(o.getActions()).containsExactly("cancel");
        assertThat(orders.mine()).hasSize(1);
        assertThatThrownBy(() -> orders.checkout(o.getId(), null))
                .isInstanceOf(BusinessException.class);

        actAs(other);
        assertThatThrownBy(() -> orders.accept(o.getId(), null))
                .isInstanceOf(ForbiddenOperationException.class);

        actAs(supplier);
        ProductOrderResponse accepted = orders.accept(o.getId(), "Ready in 3 days");
        assertThat(accepted.getStatus()).isEqualTo(ProductOrder.Status.ACCEPTED);
        assertThat(accepted.getPaymentStatus()).isEqualTo(ProductOrder.PaymentStatus.PENDING);
        assertThat(accepted.getBuyer()).isNotNull();
        assertThat(accepted.getActions()).contains("reject").doesNotContain("dispatch");
        assertThatThrownBy(() -> orders.dispatch(o.getId(), null))
                .isInstanceOf(BusinessException.class);

        actAsBuyer();
        ProductOrderResponse view = orders.one(o.getId());
        assertThat(view.getActions()).containsExactlyInAnyOrder("cancel", "pay");
        assertThat(view.isCheckoutAvailable()).isTrue();
        CheckoutResponse checkout = orders.checkout(o.getId(), null);
        assertThat(checkout.getCheckoutUrl()).isEqualTo("https://checkout.chapa.co/x");
        String txRef = orders.load(o.getId()).getTxRef();
        assertThat(txRef).hasSizeLessThanOrEqualTo(20).contains("-P1-");
        assertThat(orders.ownsTxRef(txRef)).isTrue();

        SecurityContextHolder.clearContext();
        when(chapa.verify(anyString()))
                .thenReturn(
                        new ChapaVerifyResult(
                                "success",
                                new BigDecimal("11500"),
                                "ETB",
                                "CHAPA-REF",
                                txRef,
                                "telebirr",
                                "payment",
                                null));
        orders.handleProviderNotification(txRef);
        orders.handleProviderNotification(txRef); // repeated webhook is harmless
        ProductOrder paid = orders.load(o.getId());
        assertThat(paid.getStatus()).isEqualTo(ProductOrder.Status.PAID);
        assertThat(paid.getPaymentStatus()).isEqualTo(ProductOrder.PaymentStatus.PAID);
        assertThat(paid.getPaymentReference()).isEqualTo("CHAPA-REF");

        actAs(supplier);
        assertThat(orders.dispatch(o.getId(), "Truck ABC-123").getStatus())
                .isEqualTo(ProductOrder.Status.DISPATCHED);
        assertThat(orders.sellerBoard(ProductOrder.Status.DISPATCHED)).hasSize(1);

        actAsBuyer();
        ProductOrderResponse done = orders.confirmDelivery(o.getId(), "All bags received");
        assertThat(done.getStatus()).isEqualTo(ProductOrder.Status.COMPLETED);
        assertThat(done.getHistory())
                .extracting(OrderHistoryResponse::getStatus)
                .containsExactly(
                        ProductOrder.Status.PLACED,
                        ProductOrder.Status.ACCEPTED,
                        ProductOrder.Status.PAID,
                        ProductOrder.Status.DISPATCHED,
                        ProductOrder.Status.DELIVERED,
                        ProductOrder.Status.COMPLETED);
    }

    @Test
    void quoteCycleEndsInBankTransferOrderConfirmedBySeller() {
        actAsBuyer();
        QuoteRequestCreate rq = new QuoteRequestCreate();
        rq.setListingId(cement.getId());
        rq.setQuantity(new BigDecimal("200"));
        rq.setMessage("Need delivery to Adama");
        rq.setDeliveryRegion("Oromia");
        rq.setNeededBy(LocalDate.now().plusDays(10));
        QuoteRequestResponse req = quotes.create(rq);
        assertThat(req.getStatus()).isEqualTo(QuoteRequest.Status.OPEN);
        assertThat(quotes.mine()).hasSize(1);

        actAs(supplier);
        assertThat(quotes.inbox()).hasSize(1);
        assertThat(quotes.inbox().get(0).getBuyer()).isNotNull();
        QuoteCreate qc = new QuoteCreate();
        qc.setUnitPrice(new BigDecimal("1100"));
        qc.setQuantity(new BigDecimal("200"));
        qc.setLeadTimeDays(5);
        qc.setValidUntil(LocalDate.now().plusDays(7));
        qc.setNotes("Includes delivery to Adama");
        QuoteRequestResponse quoted = quotes.quote(req.getId(), qc);
        assertThat(quoted.getStatus()).isEqualTo(QuoteRequest.Status.QUOTED);
        assertThat(quoted.getQuotes()).hasSize(1);
        assertThat(quoted.getQuotes().get(0).getTotal()).isEqualByComparingTo("220000.00");
        // A second quote replaces the first.
        qc.setUnitPrice(new BigDecimal("1080"));
        quoted = quotes.quote(req.getId(), qc);
        assertThat(quoted.getQuotes())
                .extracting(QuoteResponse::getStatus)
                .containsExactly(Quote.Status.SENT, Quote.Status.WITHDRAWN);
        UUID quoteId = quoted.getQuotes().get(0).getId();

        actAsBuyer();
        ProductOrderCreate c = order(ProductOrder.PaymentMethod.BANK_TRANSFER, null);
        ProductOrderResponse o = quotes.accept(req.getId(), quoteId, c);
        assertThat(o.getQuoteId()).isEqualTo(quoteId);
        assertThat(o.getSubtotal()).isEqualByComparingTo("216000.00");
        assertThat(o.getItems().get(0).getQuantity()).isEqualByComparingTo("200");
        assertThat(quotes.one(req.getId()).getStatus()).isEqualTo(QuoteRequest.Status.ACCEPTED);
        assertThatThrownBy(() -> quotes.accept(req.getId(), quoteId, c))
                .isInstanceOf(BusinessException.class);

        actAs(supplier);
        orders.accept(o.getId(), null);
        actAsBuyer();
        assertThat(orders.one(o.getId()).getActions()).contains("uploadSlip").doesNotContain("pay");
        actAs(supplier);
        ProductOrderResponse paid = orders.confirmPayment(o.getId(), "CBE-TRX-99", false);
        assertThat(paid.getStatus()).isEqualTo(ProductOrder.Status.PAID);
        assertThat(paid.getPaymentReference()).isEqualTo("CBE-TRX-99");
        assertThat(orders.sellerStats(0).getPaid()).isEqualTo(1);
    }

    @Test
    void onDeliveryOrderCompletesWhenSellerConfirmsCash() {
        actAsBuyer();
        ProductOrderResponse o =
                orders.place(order(ProductOrder.PaymentMethod.ON_DELIVERY, new BigDecimal("20")));
        actAs(supplier);
        orders.accept(o.getId(), null);
        assertThat(orders.one(o.getId()).getActions()).contains("dispatch", "confirmPayment");
        orders.dispatch(o.getId(), null);
        actAsBuyer();
        assertThat(orders.confirmDelivery(o.getId(), null).getStatus())
                .isEqualTo(ProductOrder.Status.DELIVERED);
        actAs(supplier);
        assertThat(orders.confirmPayment(o.getId(), null, false).getStatus())
                .isEqualTo(ProductOrder.Status.COMPLETED);
    }

    @Test
    void buyerCancelsAndSellerDeclines() {
        actAsBuyer();
        ProductOrderResponse a =
                orders.place(order(ProductOrder.PaymentMethod.ONLINE, new BigDecimal("10")));
        ProductOrderResponse b =
                orders.place(order(ProductOrder.PaymentMethod.ONLINE, new BigDecimal("10")));
        assertThat(orders.cancel(a.getId(), "Changed my mind").getStatus())
                .isEqualTo(ProductOrder.Status.CANCELLED);
        actAs(supplier);
        ProductOrderResponse rejected = orders.reject(b.getId(), "Out of stock");
        assertThat(rejected.getStatus()).isEqualTo(ProductOrder.Status.REJECTED);
        assertThat(rejected.getRejectReason()).isEqualTo("Out of stock");
        assertThat(orders.adminList(null, "PO-", 0, 10).getTotalElements()).isEqualTo(2);
    }
}
