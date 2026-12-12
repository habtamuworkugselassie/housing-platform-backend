package com.housingplatform.market.service;

import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.ProductOrder.PaymentMethod;
import com.housingplatform.market.domain.ProductOrder.PaymentStatus;
import com.housingplatform.market.domain.ProductOrder.Status;
import com.housingplatform.market.domain.ProductOrderHistory;
import com.housingplatform.market.domain.ProductOrderItem;
import com.housingplatform.market.domain.Quote;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.repository.ProductOrderRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.payment.chapa.ChapaClient;
import com.housingplatform.payment.chapa.ChapaClient.InitializeRequest;
import com.housingplatform.payment.chapa.ChapaClient.InitializeResult;
import com.housingplatform.payment.chapa.ChapaClient.VerifyResult;
import com.housingplatform.payment.chapa.ChapaPaymentMethod;
import com.housingplatform.payment.chapa.ChapaProperties;
import com.housingplatform.property.service.PropertyDocumentService.DocumentFile;
import com.housingplatform.property.service.impl.PropertyDocumentServiceImpl;
import com.housingplatform.purchase.service.OnlinePaymentLimits;
import com.housingplatform.purchase.service.ProviderBankAccountSettings;
import com.housingplatform.purchase.service.PurchaseFeeSettings;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Product purchase orders: placed by a buyer against one listing (or an accepted quote), accepted
 * or declined by the seller, paid online through Chapa or by bank transfer, dispatched, and
 * confirmed delivered by the buyer. The platform fee reuses the purchase-order markup and VAT
 * settings.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProductOrderService {

    static final int MAX_TX_REF_LENGTH = 20;
    static final long MAX_SLIP_BYTES = 10L * 1024 * 1024;
    static final Set<String> SLIP_TYPES = Set.of("application/pdf", "image/jpeg", "image/png");
    private static final BigDecimal VAT = new BigDecimal("0.15");

    private final ProductOrderRepository orders;
    private final MarketListingRepository listings;
    private final MarketListingService listingService;
    private final UserRepository users;
    private final PurchaseFeeSettings fees;
    private final OnlinePaymentLimits onlineLimits;
    private final ProviderBankAccountSettings bankAccount;
    private final ChapaClient chapa;
    private final ChapaProperties chapaProperties;
    private final MediaStorageService storage;
    private final MarketNotifier notifier;
    private final ConstructionAccessGuard projectGuard;
    private final SiteStockService siteStock;
    private final MaterialOrderMirror materialMirror;
    private final ConstructionProjectRepository projects;

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl = "http://localhost:5173";

    // ------------------------------------------------------------------ buyer

    @Transactional
    public ProductOrderResponse place(ProductOrderCreate r) {
        if (r.getListingId() == null) throw new BusinessException("Choose a listing to order");
        if (r.getQuantity() == null || r.getQuantity().signum() <= 0)
            throw new BusinessException("Enter a quantity");
        MarketListing l =
                listings.findById(r.getListingId())
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Listing", r.getListingId()));
        requireOrderable(l, r.getQuantity());
        ProductOrder o = newOrder(l.getOrganization(), r);
        addItem(
                o,
                l,
                l.getTitle(),
                l.getUnit(),
                r.getQuantity(),
                l.getUnitPrice(),
                l.isVatInclusive());
        o.setCurrency(l.getCurrency());
        finish(o);
        return toResponse(o);
    }

    /**
     * A listing can be ordered straight away only when it is published, fixed-price and in stock.
     */
    private static void requireOrderable(MarketListing l, BigDecimal qty) {
        if (!l.isPublic()) throw new BusinessException("\"" + l.getTitle() + "\" is not available");
        if (l.getPriceModel() != MarketListing.PriceModel.FIXED
                && l.getPriceModel() != MarketListing.PriceModel.PER_UNIT) {
            throw new BusinessException(
                    "\"" + l.getTitle() + "\" has no fixed price; request a quote instead");
        }
        if (l.getUnitPrice() == null)
            throw new BusinessException(
                    "\"" + l.getTitle() + "\" has no price; request a quote instead");
        if (l.getMinOrderQty() != null && qty.compareTo(l.getMinOrderQty()) < 0) {
            throw new BusinessException(
                    "Minimum order for \""
                            + l.getTitle()
                            + "\" is "
                            + plain(l.getMinOrderQty())
                            + " "
                            + nz(l.getUnit()));
        }
        if (l.getStockQty() != null
                && l.getStockQty().signum() > 0
                && qty.compareTo(l.getStockQty()) > 0) {
            throw new BusinessException(
                    "Only "
                            + plain(l.getStockQty())
                            + " "
                            + nz(l.getUnit())
                            + " of \""
                            + l.getTitle()
                            + "\" in stock");
        }
    }

    /** One line of a project order: the listing, how much, and the bill line it serves. */
    public record ProjectLine(MarketListing listing, BigDecimal quantity, UUID boqItemId) {}

    /**
     * Places the lines as orders for a construction project, one order per supplier,
     * all-or-nothing: a line that cannot be ordered rejects the whole request before anything is
     * saved.
     */
    @Transactional
    public List<ProductOrderResponse> placeForProject(
            UUID projectId, UUID boqId, List<ProjectLine> lines, ProductOrderCreate common) {
        for (ProjectLine line : lines) requireOrderable(line.listing(), line.quantity());
        java.util.Map<UUID, List<ProjectLine>> bySeller = new java.util.LinkedHashMap<>();
        for (ProjectLine line : lines)
            bySeller.computeIfAbsent(
                            line.listing().getOrganization().getId(), k -> new ArrayList<>())
                    .add(line);
        List<ProductOrderResponse> out = new ArrayList<>();
        for (List<ProjectLine> group : bySeller.values()) {
            ProductOrder o = newOrder(group.get(0).listing().getOrganization(), common);
            o.setProjectId(projectId);
            o.setBoqId(boqId);
            for (ProjectLine line : group) {
                MarketListing l = line.listing();
                addItem(
                        o,
                        l,
                        l.getTitle(),
                        l.getUnit(),
                        line.quantity(),
                        l.getUnitPrice(),
                        l.isVatInclusive());
                o.getItems().get(o.getItems().size() - 1).setBoqItemId(line.boqItemId());
                o.setCurrency(l.getCurrency());
            }
            finish(o);
            out.add(toResponse(o));
        }
        return out;
    }

    private List<ProductOrder> myProjectOrders() {
        if (projectGuard.isAdmin()) return orders.findByProjectIdIsNotNullOrderByCreatedAtDesc();
        java.util.Set<UUID> ids = projectGuard.accessibleProjectIds();
        return ids.isEmpty() ? List.of() : orders.findByProjectIdInOrderByCreatedAtDesc(ids);
    }

    /** Orders placed for every construction project the caller can access. */
    @Transactional(readOnly = true)
    public List<ProductOrderResponse> forMyProjects() {
        return myProjectOrders().stream().map(this::toResponse).toList();
    }

    /**
     * Site stock per project and product, from supplier orders: received so far and still on the
     * way.
     */
    @Transactional(readOnly = true)
    public List<ProjectStockRow> projectStock() {
        java.util.Map<String, ProjectStockRow> rows = new java.util.LinkedHashMap<>();
        for (ProductOrder o : myProjectOrders()) {
            if (o.getStatus() == Status.REJECTED || o.getStatus() == Status.CANCELLED) continue;
            boolean received =
                    o.getStatus() == Status.DELIVERED || o.getStatus() == Status.COMPLETED;
            String projectName =
                    projects.findById(o.getProjectId())
                            .map(ConstructionProject::getName)
                            .orElse(null);
            for (ProductOrderItem i : o.getItems()) {
                String key =
                        o.getProjectId()
                                + "|"
                                + (i.getListing() != null ? i.getListing().getId() : i.getTitle())
                                + "|"
                                + i.getUnit();
                ProjectStockRow r =
                        rows.computeIfAbsent(
                                key,
                                k ->
                                        ProjectStockRow.builder()
                                                .projectId(o.getProjectId())
                                                .projectName(projectName)
                                                .listingId(
                                                        i.getListing() != null
                                                                ? i.getListing().getId()
                                                                : null)
                                                .title(i.getTitle())
                                                .unit(i.getUnit())
                                                .received(BigDecimal.ZERO)
                                                .onTheWay(BigDecimal.ZERO)
                                                .receivedValue(BigDecimal.ZERO)
                                                .currency(o.getCurrency())
                                                .build());
                if (received) {
                    r.setReceived(r.getReceived().add(i.getQuantity()));
                    r.setReceivedValue(r.getReceivedValue().add(i.getLineTotal()));
                } else {
                    r.setOnTheWay(r.getOnTheWay().add(i.getQuantity()));
                }
            }
        }
        return new ArrayList<>(rows.values());
    }

    /** Every order placed for a project the caller can access, newest first. */
    @Transactional(readOnly = true)
    public List<ProductOrderResponse> forProject(UUID projectId) {
        projectGuard.requireProject(projectId);
        return orders.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .map(this::toResponse)
                .toList();
    }

    /** Called by the quote service when the buyer accepts a quote. */
    @Transactional
    public ProductOrder placeFromQuote(QuoteRequest q, Quote quote, ProductOrderCreate r) {
        ProductOrder o = newOrder(q.getSeller(), r);
        MarketListing l = q.getListing();
        addItem(
                o,
                l,
                l.getTitle(),
                q.getUnit() != null ? q.getUnit() : l.getUnit(),
                quote.getQuantity(),
                quote.getUnitPrice(),
                quote.isVatInclusive());
        o.setCurrency(quote.getCurrency());
        o.setQuoteId(quote.getId());
        if (o.getDeliveryRegion() == null) o.setDeliveryRegion(q.getDeliveryRegion());
        finish(o);
        return o;
    }

    private ProductOrder newOrder(Organization seller, ProductOrderCreate r) {
        UUID userId = UserContext.getCurrentUserId();
        UUID orgId = UserContext.getCurrentUserOrganizationId().orElse(null);
        if (orgId != null && orgId.equals(seller.getId()))
            throw new BusinessException("You cannot order from your own organization");
        if (r.getPaymentMethod() == null) throw new BusinessException("Choose a payment method");
        User u = users.findById(userId).orElse(null);
        return ProductOrder.builder()
                .orderNumber(newOrderNumber())
                .seller(seller)
                .buyerUserId(userId)
                .buyerOrgId(orgId)
                .paymentMethod(r.getPaymentMethod())
                .deliveryAddress(MarketQuoteService.trim(r.getDeliveryAddress(), 500))
                .deliveryRegion(MarketQuoteService.trim(r.getDeliveryRegion(), 255))
                .contactPhone(
                        MarketQuoteService.trim(
                                r.getContactPhone() != null
                                        ? r.getContactPhone()
                                        : (u != null ? u.getPhoneNumber() : null),
                                40))
                .contactEmail(
                        MarketQuoteService.trim(
                                r.getContactEmail() != null
                                        ? r.getContactEmail()
                                        : (u != null ? u.getEmail() : null),
                                255))
                .notes(MarketQuoteService.trim(r.getNotes(), 4000))
                .build();
    }

    private static void addItem(
            ProductOrder o,
            MarketListing l,
            String title,
            String unit,
            BigDecimal qty,
            BigDecimal unitPrice,
            boolean vatIncl) {
        BigDecimal line = unitPrice.multiply(qty);
        if (!vatIncl) line = line.multiply(BigDecimal.ONE.add(VAT));
        o.getItems()
                .add(
                        ProductOrderItem.builder()
                                .order(o)
                                .listing(l)
                                .title(title)
                                .unit(unit)
                                .quantity(qty)
                                .unitPrice(unitPrice)
                                .vatInclusive(vatIncl)
                                .lineTotal(line.setScale(2, RoundingMode.HALF_UP))
                                .sortOrder(o.getItems().size())
                                .build());
    }

    private void finish(ProductOrder o) {
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (ProductOrderItem i : o.getItems()) {
            subtotal = subtotal.add(i.getLineTotal());
            if (!i.isVatInclusive()) {
                vat =
                        vat.add(
                                i.getLineTotal()
                                        .subtract(
                                                i.getLineTotal()
                                                        .divide(
                                                                BigDecimal.ONE.add(VAT),
                                                                2,
                                                                RoundingMode.HALF_UP)));
            }
        }
        o.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
        o.setVatAmount(vat.setScale(2, RoundingMode.HALF_UP));
        PurchaseFeeSettings.Quote fee = fees.quote(o.getSubtotal());
        o.setFeeMarkupPercent(fee.markupPercent());
        o.setFeeMarkupAmount(fee.markupAmount());
        o.setFeeVatRate(fee.vatRate());
        o.setFeeVatAmount(fee.vatAmount());
        o.setTotal(o.getSubtotal().add(fee.total()).setScale(2, RoundingMode.HALF_UP));
        o.setStatus(Status.PLACED);
        record(o, Status.PLACED, null);
        ProductOrder saved = orders.save(o);
        materialMirror.sync(saved);
        notifier.orderPlaced(saved);
    }

    @Transactional(readOnly = true)
    public List<ProductOrderResponse> mine() {
        return orders.findByBuyerUserIdOrderByCreatedAtDesc(UserContext.getCurrentUserId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductOrderResponse one(UUID id) {
        return toResponse(loadViewable(id));
    }

    @Transactional
    public ProductOrderResponse cancel(UUID id, String reason) {
        ProductOrder o = loadOwn(id);
        if (o.getStatus() != Status.PLACED && o.getStatus() != Status.ACCEPTED) {
            throw new BusinessException("The order can no longer be cancelled; contact the seller");
        }
        if (o.getPaymentStatus() == PaymentStatus.PAID)
            throw new BusinessException("A paid order cannot be cancelled here; contact support");
        move(o, Status.CANCELLED, MarketQuoteService.trim(reason, 500));
        o.setCancelReason(MarketQuoteService.trim(reason, 500));
        orders.save(o);
        notifier.buyerUpdatedOrder(o, "cancelled by the buyer");
        return toResponse(o);
    }

    @Transactional
    public CheckoutResponse checkout(UUID id, ChapaPaymentMethod method) {
        ProductOrder o = loadOwn(id);
        if (o.getStatus() != Status.ACCEPTED)
            throw new BusinessException("The seller has not accepted the order yet");
        if (o.getPaymentMethod() != PaymentMethod.ONLINE)
            throw new BusinessException("This order is not paid online");
        if (o.getPaymentStatus() == PaymentStatus.PAID)
            throw new BusinessException("The order is already paid");
        if (!chapa.isConfigured())
            throw new BusinessException(
                    "Online payment is not available right now; pay by bank transfer");
        Currency cur = Currency.USD.getCode().equals(o.getCurrency()) ? Currency.USD : Currency.ETB;
        BigDecimal max = onlineLimits.maxFor(cur);
        if (max != null && o.getTotal().compareTo(max) > 0) {
            throw new BusinessException(
                    "Online payments are limited to "
                            + cur.getCode()
                            + " "
                            + plain(max)
                            + "; pay by bank transfer");
        }
        if (o.getPaymentStatus() == PaymentStatus.PENDING && o.getTxRef() != null) {
            VerifyResult existing = safeVerify(o.getTxRef());
            if (existing != null && existing.isSuccess()) {
                apply(o, existing);
                return checkoutResponse(o);
            }
            if (existing == null || !existing.isFailed()) return checkoutResponse(o);
        }
        User buyer = users.findById(o.getBuyerUserId()).orElse(null);
        if (method == null && buyer != null) method = buyer.getPreferredPaymentMethod();
        if (cur == Currency.USD) method = ChapaPaymentMethod.CARD;
        String txRef = newTxRef(o.getOrderNumber(), o.getPaymentAttempts() + 1);
        InitializeResult result =
                chapa.initialize(
                        new InitializeRequest(
                                o.getTotal(),
                                o.getCurrency(),
                                txRef,
                                o.getContactEmail() != null
                                        ? o.getContactEmail()
                                        : (buyer != null ? buyer.getEmail() : null),
                                buyer != null ? buyer.getFirstName() : null,
                                buyer != null ? buyer.getLastName() : null,
                                method != null
                                                && method != ChapaPaymentMethod.CARD
                                                && buyer != null
                                                && buyer.getPaymentPhone() != null
                                        ? buyer.getPaymentPhone()
                                        : o.getContactPhone(),
                                callbackUrl(),
                                returnUrl(o),
                                "Order "
                                        + o.getOrderNumber()
                                                .substring(o.getOrderNumber().lastIndexOf('-') + 1),
                                "Marketplace order "
                                        + o.getOrderNumber()
                                        + " to "
                                        + o.getSeller().getName(),
                                method != null ? method.preferredPaymentMethods() : List.of()));
        o.setTxRef(txRef);
        o.setCheckoutUrl(result.checkoutUrl());
        o.setPaymentStatus(PaymentStatus.PENDING);
        o.setPaymentAttempts(o.getPaymentAttempts() + 1);
        orders.save(o);
        return checkoutResponse(o);
    }

    /** Called when the buyer returns from Chapa: asks the provider and applies the outcome. */
    @Transactional
    public ProductOrderResponse confirmOnline(UUID id) {
        ProductOrder o = loadOwn(id);
        if (o.getPaymentStatus() == PaymentStatus.PENDING && o.getTxRef() != null) {
            apply(o, chapa.verify(o.getTxRef()));
        }
        return toResponse(o);
    }

    @Transactional
    public ProductOrderResponse uploadSlip(UUID id, MultipartFile slip, String reference) {
        ProductOrder o = loadOwn(id);
        if (o.getStatus() != Status.ACCEPTED)
            throw new BusinessException("The seller has not accepted the order yet");
        if (o.getPaymentMethod() != PaymentMethod.BANK_TRANSFER)
            throw new BusinessException("This order is not paid by bank transfer");
        if (o.getPaymentStatus() == PaymentStatus.PAID)
            throw new BusinessException("The order is already paid");
        if (slip == null || slip.isEmpty())
            throw new BusinessException("Attach the transfer receipt");
        if (slip.getSize() > MAX_SLIP_BYTES)
            throw new BusinessException("The receipt may be at most 10 MB");
        String type =
                PropertyDocumentServiceImpl.normaliseType(
                        slip.getContentType(), slip.getOriginalFilename());
        if (!SLIP_TYPES.contains(type))
            throw new BusinessException("Upload the receipt as PDF, JPEG or PNG");
        if (o.getSlipUrl() != null) storage.deleteByUrl(o.getSlipUrl());
        o.setSlipUrl(storage.save(slip, "private/order-slips/" + o.getId()));
        o.setSlipFileName(safeName(slip.getOriginalFilename()));
        o.setSlipContentType(type);
        o.setPaymentReference(MarketQuoteService.trim(reference, 255));
        o.setPaymentStatus(PaymentStatus.SUBMITTED);
        orders.save(o);
        notifier.buyerUpdatedOrder(o, "transfer receipt uploaded, please confirm the payment");
        return toResponse(o);
    }

    @Transactional(readOnly = true)
    public DocumentFile slip(UUID id) {
        ProductOrder o = loadViewable(id);
        if (o.getSlipUrl() == null) throw new ResourceNotFoundException("OrderSlip", id);
        try {
            Path path = storage.resolveUploadPath(o.getSlipUrl());
            return new DocumentFile(
                    path,
                    o.getSlipFileName() != null ? o.getSlipFileName() : "receipt",
                    o.getSlipContentType() != null
                            ? o.getSlipContentType()
                            : "application/octet-stream",
                    java.nio.file.Files.size(path));
        } catch (IOException e) {
            throw new ResourceNotFoundException("OrderSlip", id);
        }
    }

    @Transactional
    public ProductOrderResponse confirmDelivery(UUID id, String note) {
        ProductOrder o = loadBuyerSide(id);
        if (o.getStatus() != Status.DISPATCHED)
            throw new BusinessException("The order has not been dispatched yet");
        o.setDeliveredAt(LocalDateTime.now());
        if (o.getPaymentStatus() == PaymentStatus.PAID) {
            move(o, Status.DELIVERED, note);
            o.setCompletedAt(LocalDateTime.now());
            move(o, Status.COMPLETED, null);
        } else {
            move(o, Status.DELIVERED, note);
        }
        orders.save(o);
        siteStock.receive(o);
        notifier.buyerUpdatedOrder(o, "delivery confirmed by the buyer");
        return toResponse(o);
    }

    // ------------------------------------------------------------------ seller

    @Transactional(readOnly = true)
    public List<ProductOrderResponse> sellerBoard(Status status) {
        Organization org = listingService.sellerOrganization();
        return orders.findBySellerIdOrderByCreatedAtDesc(org.getId()).stream()
                .filter(o -> status == null || o.getStatus() == status)
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public SellerOrderStats sellerStats(long openQuotes) {
        Organization org = listingService.sellerOrganization();
        return SellerOrderStats.builder()
                .placed(orders.countBySellerIdAndStatus(org.getId(), Status.PLACED))
                .accepted(orders.countBySellerIdAndStatus(org.getId(), Status.ACCEPTED))
                .paid(orders.countBySellerIdAndStatus(org.getId(), Status.PAID))
                .dispatched(orders.countBySellerIdAndStatus(org.getId(), Status.DISPATCHED))
                .openQuotes(openQuotes)
                .build();
    }

    @Transactional
    public ProductOrderResponse accept(UUID id, String note) {
        ProductOrder o = loadForSeller(id);
        if (o.getStatus() != Status.PLACED)
            throw new BusinessException("Only a newly placed order can be accepted");
        o.setAcceptedAt(LocalDateTime.now());
        o.setSellerNote(MarketQuoteService.trim(note, 4000));
        if (o.getPaymentMethod() != PaymentMethod.ON_DELIVERY)
            o.setPaymentStatus(PaymentStatus.PENDING);
        move(o, Status.ACCEPTED, note);
        orders.save(o);
        notifier.orderStatusChanged(o, note);
        return toResponse(o);
    }

    @Transactional
    public ProductOrderResponse reject(UUID id, String reason) {
        ProductOrder o = loadForSeller(id);
        if (o.getStatus() != Status.PLACED && o.getStatus() != Status.ACCEPTED)
            throw new BusinessException("The order can no longer be declined");
        if (o.getPaymentStatus() == PaymentStatus.PAID)
            throw new BusinessException(
                    "A paid order cannot be declined; contact support for a refund");
        o.setRejectReason(MarketQuoteService.trim(reason, 500));
        move(o, Status.REJECTED, reason);
        orders.save(o);
        notifier.orderStatusChanged(o, reason);
        return toResponse(o);
    }

    /** Seller (or admin) confirms a bank transfer or cash on delivery. */
    @Transactional
    public ProductOrderResponse confirmPayment(UUID id, String reference, boolean admin) {
        ProductOrder o = admin ? load(id) : loadForSeller(id);
        if (o.getPaymentStatus() == PaymentStatus.PAID)
            throw new BusinessException("The order is already paid");
        if (o.getPaymentMethod() == PaymentMethod.ONLINE && !admin)
            throw new BusinessException("Online payments are confirmed by the provider");
        if (!o.isOpen() || o.getStatus() == Status.PLACED)
            throw new BusinessException("Accept the order before confirming its payment");
        o.setPaymentStatus(PaymentStatus.PAID);
        o.setPaidAt(LocalDateTime.now());
        if (reference != null && !reference.isBlank())
            o.setPaymentReference(MarketQuoteService.trim(reference, 255));
        if (o.getStatus() == Status.ACCEPTED) {
            move(o, Status.PAID, "Payment confirmed");
        } else if (o.getStatus() == Status.DELIVERED) {
            o.setCompletedAt(LocalDateTime.now());
            move(o, Status.COMPLETED, "Payment received on delivery");
        } else {
            record(o, o.getStatus(), "Payment confirmed");
        }
        orders.save(o);
        notifier.orderStatusChanged(o, null);
        return toResponse(o);
    }

    @Transactional
    public ProductOrderResponse dispatch(UUID id, String note) {
        ProductOrder o = loadForSeller(id);
        boolean payLater = o.getPaymentMethod() == PaymentMethod.ON_DELIVERY;
        if (!(o.getStatus() == Status.PAID || (payLater && o.getStatus() == Status.ACCEPTED))) {
            throw new BusinessException("The order must be paid before dispatch");
        }
        o.setDispatchedAt(LocalDateTime.now());
        move(o, Status.DISPATCHED, note);
        orders.save(o);
        notifier.orderStatusChanged(o, note);
        return toResponse(o);
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public Page<ProductOrderResponse> adminList(Status status, String q, int page, int size) {
        Specification<ProductOrder> spec = (root, cq, cb) -> cb.conjunction();
        if (status != null) spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), status));
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase() + "%";
            spec =
                    spec.and(
                            (root, cq, cb) ->
                                    cb.or(
                                            cb.like(cb.lower(root.get("orderNumber")), like),
                                            cb.like(
                                                    cb.lower(root.get("seller").get("name")),
                                                    like)));
        }
        return orders.findAll(
                        spec,
                        PageRequest.of(
                                Math.max(0, page),
                                Math.min(Math.max(1, size), 100),
                                Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(this::toResponse);
    }

    @Transactional
    public ProductOrderResponse adminCancel(UUID id, String reason) {
        ProductOrder o = load(id);
        if (!o.isOpen()) throw new BusinessException("The order is already closed");
        o.setCancelReason(MarketQuoteService.trim(reason, 500));
        move(o, Status.CANCELLED, reason);
        orders.save(o);
        notifier.orderStatusChanged(o, reason);
        return toResponse(o);
    }

    // ------------------------------------------------------------------ provider

    public boolean ownsTxRef(String txRef) {
        return txRef != null && orders.findByTxRef(txRef).isPresent();
    }

    @Transactional
    public void handleProviderNotification(String txRef) {
        ProductOrder o =
                orders.findByTxRef(txRef)
                        .orElseThrow(() -> new ResourceNotFoundException("ProductOrder", txRef));
        if (o.getPaymentStatus() != PaymentStatus.PENDING) return;
        apply(o, chapa.verify(txRef));
    }

    private void apply(ProductOrder o, VerifyResult result) {
        if (result == null) return;
        if (result.isSuccess()) {
            if (result.amount() != null && result.amount().compareTo(o.getTotal()) < 0) {
                log.warn(
                        "Chapa paid {} for order {} expecting {}",
                        result.amount(),
                        o.getOrderNumber(),
                        o.getTotal());
            }
            o.setPaymentStatus(PaymentStatus.PAID);
            o.setPaidAt(LocalDateTime.now());
            o.setPaymentReference(result.reference() != null ? result.reference() : result.txRef());
            o.setCheckoutUrl(null);
            if (o.getStatus() == Status.ACCEPTED) move(o, Status.PAID, "Paid online");
            else record(o, o.getStatus(), "Paid online");
            orders.save(o);
            notifier.orderStatusChanged(o, null);
        } else if (result.isFailed()) {
            o.setPaymentStatus(PaymentStatus.FAILED);
            o.setCheckoutUrl(null);
            orders.save(o);
        }
    }

    private VerifyResult safeVerify(String txRef) {
        try {
            return chapa.verify(txRef);
        } catch (RuntimeException e) {
            log.warn("Could not verify {} before restarting checkout: {}", txRef, e.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------ internals

    private void move(ProductOrder o, Status to, String note) {
        o.setStatus(to);
        record(o, to, note);
        if (o.getId() != null) materialMirror.sync(o);
    }

    private static void record(ProductOrder o, Status s, String note) {
        o.getHistory()
                .add(
                        ProductOrderHistory.builder()
                                .order(o)
                                .status(s)
                                .note(MarketQuoteService.trim(note, 1000))
                                .actorUserId(UserContext.getCurrentUserIdOrNull())
                                .build());
    }

    private String newOrderNumber() {
        String n;
        do {
            n =
                    "PO-"
                            + Year.now().getValue()
                            + "-"
                            + UUID.randomUUID()
                                    .toString()
                                    .replace("-", "")
                                    .substring(0, 8)
                                    .toUpperCase(Locale.ROOT);
        } while (orders.existsByOrderNumber(n));
        return n;
    }

    /** {@code <order code>-P<attempt>-<random>}, within Chapa's 20-character limit. */
    static String newTxRef(String orderNumber, int attempt) {
        String code = orderNumber.substring(orderNumber.lastIndexOf('-') + 1);
        String random =
                UUID.randomUUID()
                        .toString()
                        .replace("-", "")
                        .substring(0, 4)
                        .toUpperCase(Locale.ROOT);
        String suffix = "-P" + attempt + "-" + random;
        int room = MAX_TX_REF_LENGTH - suffix.length();
        return (code.length() > room ? code.substring(0, room) : code) + suffix;
    }

    private String callbackUrl() {
        String base = chapaProperties.getPublicApiBaseUrl();
        if (base == null || base.isBlank()) return null;
        return base.replaceAll("/$", "") + "/api/v1/payments/chapa/webhook";
    }

    private String returnUrl(ProductOrder o) {
        String pub = chapaProperties.getPublicApiBaseUrl();
        String base =
                frontendBaseUrl != null && frontendBaseUrl.startsWith("https://")
                                || pub == null
                                || !pub.startsWith("https://")
                        ? frontendBaseUrl
                        : pub;
        return (base == null ? "" : base.replaceAll("/$", ""))
                + "/my/orders/"
                + o.getId()
                + "?payment=return";
    }

    public ProductOrder load(UUID id) {
        return orders.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("ProductOrder", id));
    }

    private ProductOrder loadOwn(UUID id) {
        ProductOrder o = load(id);
        if (!o.getBuyerUserId().equals(UserContext.getCurrentUserId()))
            throw new ResourceNotFoundException("ProductOrder", id);
        return o;
    }

    private ProductOrder loadForSeller(UUID id) {
        ProductOrder o = load(id);
        if (!isSeller(o))
            throw new ForbiddenOperationException("This order belongs to another seller");
        return o;
    }

    private ProductOrder loadViewable(UUID id) {
        ProductOrder o = load(id);
        if (!isBuyer(o) && !isSeller(o) && !UserContext.isAdmin() && !onProjectTeam(o))
            throw new ResourceNotFoundException("ProductOrder", id);
        return o;
    }

    /** Anyone with access to the order's construction project (site engineer, manager, company). */
    private boolean onProjectTeam(ProductOrder o) {
        return o.getProjectId() != null && projectGuard.canAccessProjectId(o.getProjectId());
    }

    /** The buyer, or a member of the project the order was placed for. */
    private ProductOrder loadBuyerSide(UUID id) {
        ProductOrder o = load(id);
        if (!isBuyer(o) && !onProjectTeam(o))
            throw new ResourceNotFoundException("ProductOrder", id);
        return o;
    }

    private static boolean isBuyer(ProductOrder o) {
        UUID me = UserContext.getCurrentUserIdOrNull();
        return me != null && me.equals(o.getBuyerUserId());
    }

    private static boolean isSeller(ProductOrder o) {
        return UserContext.getCurrentUserOrganizationId()
                .map(x -> x.equals(o.getSeller().getId()))
                .orElse(false);
    }

    private static String safeName(String name) {
        if (name == null || name.isBlank()) return "receipt";
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\r\\n\"]", "");
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    // ------------------------------------------------------------------ mapping

    private CheckoutResponse checkoutResponse(ProductOrder o) {
        return CheckoutResponse.builder()
                .orderId(o.getId())
                .checkoutUrl(o.getCheckoutUrl())
                .paymentStatus(o.getPaymentStatus())
                .build();
    }

    public ProductOrderResponse toResponse(ProductOrder o) {
        boolean buyer = isBuyer(o);
        boolean seller = isSeller(o);
        boolean admin = UserContext.isAdmin();
        List<String> actions = new ArrayList<>();
        if (buyer) {
            if (o.getStatus() == Status.PLACED
                    || (o.getStatus() == Status.ACCEPTED
                            && o.getPaymentStatus() != PaymentStatus.PAID)) actions.add("cancel");
            if (o.getStatus() == Status.ACCEPTED && o.getPaymentStatus() != PaymentStatus.PAID) {
                if (o.getPaymentMethod() == PaymentMethod.ONLINE) actions.add("pay");
                if (o.getPaymentMethod() == PaymentMethod.BANK_TRANSFER) actions.add("uploadSlip");
            }
            if (o.getStatus() == Status.DISPATCHED) actions.add("confirmDelivery");
        } else if (onProjectTeam(o) && o.getStatus() == Status.DISPATCHED) {
            actions.add("confirmDelivery");
        }
        if (seller) {
            if (o.getStatus() == Status.PLACED) {
                actions.add("accept");
                actions.add("reject");
            }
            if (o.getStatus() == Status.ACCEPTED && o.getPaymentStatus() != PaymentStatus.PAID)
                actions.add("reject");
            if (o.getPaymentMethod() != PaymentMethod.ONLINE
                    && o.getPaymentStatus() != PaymentStatus.PAID
                    && (o.getStatus() == Status.ACCEPTED || o.getStatus() == Status.DELIVERED))
                actions.add("confirmPayment");
            if (o.getStatus() == Status.PAID
                    || (o.getStatus() == Status.ACCEPTED
                            && o.getPaymentMethod() == PaymentMethod.ON_DELIVERY))
                actions.add("dispatch");
        }
        if (admin) {
            if (o.isOpen()) actions.add("adminCancel");
            if (o.getPaymentStatus() != PaymentStatus.PAID
                    && o.getStatus() != Status.PLACED
                    && o.isOpen()) actions.add("confirmPayment");
        }
        Currency cur = Currency.USD.getCode().equals(o.getCurrency()) ? Currency.USD : Currency.ETB;
        boolean payable =
                buyer
                        && o.getStatus() == Status.ACCEPTED
                        && o.getPaymentStatus() != PaymentStatus.PAID;
        return ProductOrderResponse.builder()
                .id(o.getId())
                .orderNumber(o.getOrderNumber())
                .seller(listingService.sellerSummary(o.getSeller()))
                .buyer(seller || admin ? buyerSummary(o) : null)
                .quoteId(o.getQuoteId())
                .projectId(o.getProjectId())
                .projectName(
                        o.getProjectId() == null
                                ? null
                                : projects.findById(o.getProjectId())
                                        .map(ConstructionProject::getName)
                                        .orElse(null))
                .boqId(o.getBoqId())
                .status(o.getStatus())
                .paymentMethod(o.getPaymentMethod())
                .paymentStatus(o.getPaymentStatus())
                .currency(o.getCurrency())
                .subtotal(o.getSubtotal())
                .vatAmount(o.getVatAmount())
                .feeMarkupPercent(o.getFeeMarkupPercent())
                .feeMarkupAmount(o.getFeeMarkupAmount())
                .feeVatRate(o.getFeeVatRate())
                .feeVatAmount(o.getFeeVatAmount())
                .feeTotal(o.feeTotal())
                .total(o.getTotal())
                .deliveryAddress(o.getDeliveryAddress())
                .deliveryRegion(o.getDeliveryRegion())
                .contactPhone(o.getContactPhone())
                .contactEmail(o.getContactEmail())
                .notes(o.getNotes())
                .sellerNote(o.getSellerNote())
                .rejectReason(o.getRejectReason())
                .cancelReason(o.getCancelReason())
                .checkoutUrl(buyer ? o.getCheckoutUrl() : null)
                .checkoutAvailable(
                        payable
                                && o.getPaymentMethod() == PaymentMethod.ONLINE
                                && chapa.isConfigured())
                .onlineMaxPerPayment(payable ? onlineLimits.maxFor(cur) : null)
                .onlineMethods(
                        payable
                                ? (cur == Currency.USD
                                        ? List.of(ChapaPaymentMethod.CARD)
                                        : List.of(ChapaPaymentMethod.values()))
                                : List.of())
                .bankAccount(
                        payable && o.getPaymentMethod() == PaymentMethod.BANK_TRANSFER
                                ? bankAccount.get()
                                : null)
                .transferReference(o.getOrderNumber())
                .paymentReference(o.getPaymentReference())
                .paidAt(o.getPaidAt())
                .hasSlip(o.getSlipUrl() != null)
                .slipFileName(o.getSlipFileName())
                .acceptedAt(o.getAcceptedAt())
                .dispatchedAt(o.getDispatchedAt())
                .deliveredAt(o.getDeliveredAt())
                .completedAt(o.getCompletedAt())
                .items(
                        o.getItems().stream()
                                .map(
                                        i ->
                                                OrderItemResponse.builder()
                                                        .id(i.getId())
                                                        .listingId(
                                                                i.getListing() != null
                                                                        ? i.getListing().getId()
                                                                        : null)
                                                        .boqItemId(i.getBoqItemId())
                                                        .listingSlug(
                                                                i.getListing() != null
                                                                        ? i.getListing().getSlug()
                                                                        : null)
                                                        .title(i.getTitle())
                                                        .unit(i.getUnit())
                                                        .quantity(i.getQuantity())
                                                        .unitPrice(i.getUnitPrice())
                                                        .vatInclusive(i.isVatInclusive())
                                                        .lineTotal(i.getLineTotal())
                                                        .imageUrl(
                                                                i.getListing() != null
                                                                                && !i.getListing()
                                                                                        .getImages()
                                                                                        .isEmpty()
                                                                        ? i.getListing()
                                                                                .getImages()
                                                                                .get(0)
                                                                                .getImageUrl()
                                                                        : null)
                                                        .build())
                                .toList())
                .history(
                        o.getHistory().stream()
                                .map(
                                        h ->
                                                OrderHistoryResponse.builder()
                                                        .status(h.getStatus())
                                                        .note(h.getNote())
                                                        .actorUserId(h.getActorUserId())
                                                        .at(h.getCreatedAt())
                                                        .build())
                                .toList())
                .actions(actions)
                .createdAt(o.getCreatedAt())
                .updatedAt(o.getUpdatedAt())
                .build();
    }

    private BuyerSummary buyerSummary(ProductOrder o) {
        User u = users.findById(o.getBuyerUserId()).orElse(null);
        return BuyerSummary.builder()
                .userId(o.getBuyerUserId())
                .name(u == null ? null : (nz(u.getFirstName()) + " " + nz(u.getLastName())).trim())
                .email(
                        o.getContactEmail() != null
                                ? o.getContactEmail()
                                : (u == null ? null : u.getEmail()))
                .phone(o.getContactPhone())
                .organizationId(o.getBuyerOrgId())
                .organizationName(
                        u != null && u.getOrganization() != null
                                ? u.getOrganization().getName()
                                : null)
                .build();
    }
}
