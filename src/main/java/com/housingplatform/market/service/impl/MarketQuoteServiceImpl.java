package com.housingplatform.market.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.Quote;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.dto.MarketDtos.SellerSummary;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.repository.QuoteRepository;
import com.housingplatform.market.repository.QuoteRequestRepository;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.MarketNotifier;
import com.housingplatform.market.service.MarketQuoteService;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link MarketQuoteService}. */
@Service
@RequiredArgsConstructor
public class MarketQuoteServiceImpl implements MarketQuoteService {

    /** A request nobody answered is closed after this many days. */
    static final int REQUEST_TTL_DAYS = 14;

    private final QuoteRequestRepository requests;
    private final QuoteRepository quotes;
    private final MarketListingRepository listings;
    private final MarketListingService listingService;
    private final ProductOrderService orders;
    private final UserRepository users;
    private final MarketNotifier notifier;

    // ------------------------------------------------------------------ buyer

    @Override
    @Transactional
    public QuoteRequestResponse create(QuoteRequestCreate r) {
        UUID userId = UserContext.getCurrentUserId();
        MarketListing l =
                listings.findById(r.getListingId())
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Listing", r.getListingId()));
        if (!l.isPublic()) throw new BusinessException("This listing is not available");
        UUID orgId = UserContext.getCurrentUserOrganizationId().orElse(null);
        if (orgId != null && orgId.equals(l.getOrganization().getId())) {
            throw new BusinessException("You cannot request a quote from your own organization");
        }
        QuoteRequest q =
                QuoteRequest.builder()
                        .listing(l)
                        .seller(l.getOrganization())
                        .buyerUserId(userId)
                        .buyerOrgId(orgId)
                        .quantity(r.getQuantity())
                        .unit(r.getUnit() != null ? r.getUnit() : l.getUnit())
                        .message(MarketQuoteService.trim(r.getMessage(), 4000))
                        .deliveryRegion(MarketQuoteService.trim(r.getDeliveryRegion(), 255))
                        .neededBy(r.getNeededBy())
                        .expiresAt(LocalDateTime.now().plusDays(REQUEST_TTL_DAYS))
                        .build();
        q = requests.save(q);
        listings.incrementEnquiries(l.getId());
        notifier.quoteRequested(q);
        return toResponse(q, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<QuoteRequestResponse> mine() {
        UUID userId = UserContext.getCurrentUserId();
        return requests.findByBuyerUserIdOrderByCreatedAtDesc(userId).stream()
                .map(q -> toResponse(q, false))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public QuoteRequestResponse one(UUID id) {
        QuoteRequest q = load(id);
        boolean buyer = q.getBuyerUserId().equals(UserContext.getCurrentUserId());
        boolean seller = isSeller(q);
        if (!buyer && !seller && !UserContext.isAdmin())
            throw new ResourceNotFoundException("QuoteRequest", id);
        return toResponse(q, seller || UserContext.isAdmin());
    }

    @Override
    @Transactional
    public QuoteRequestResponse cancel(UUID id) {
        QuoteRequest q = loadOwn(id);
        if (q.getStatus() == QuoteRequest.Status.ACCEPTED)
            throw new BusinessException("An accepted request cannot be cancelled");
        q.setStatus(QuoteRequest.Status.CANCELLED);
        q.getQuotes()
                .forEach(
                        x -> {
                            if (x.getStatus() == Quote.Status.SENT)
                                x.setStatus(Quote.Status.REJECTED);
                        });
        return toResponse(requests.save(q), false);
    }

    /** Accepts one of the seller's quotes and places the order it describes. */
    @Override
    @Transactional
    public ProductOrderResponse accept(UUID requestId, UUID quoteId, ProductOrderCreate details) {
        QuoteRequest q = loadOwn(requestId);
        Quote quote =
                q.getQuotes().stream()
                        .filter(x -> x.getId().equals(quoteId))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Quote", quoteId));
        if (quote.getStatus() != Quote.Status.SENT)
            throw new BusinessException("This quote is no longer open");
        if (quote.isExpired()) {
            quote.setStatus(Quote.Status.EXPIRED);
            throw new BusinessException("This quote has expired; ask the seller for a new one");
        }
        ProductOrder order = orders.placeFromQuote(q, quote, details);
        quote.setStatus(Quote.Status.ACCEPTED);
        quote.setOrderId(order.getId());
        q.getQuotes()
                .forEach(
                        x -> {
                            if (x != quote && x.getStatus() == Quote.Status.SENT)
                                x.setStatus(Quote.Status.REJECTED);
                        });
        q.setStatus(QuoteRequest.Status.ACCEPTED);
        requests.save(q);
        notifier.quoteAccepted(q, order);
        return orders.toResponse(order);
    }

    // ------------------------------------------------------------------ seller

    @Override
    @Transactional(readOnly = true)
    public List<QuoteRequestResponse> inbox() {
        Organization org = listingService.sellerOrganization();
        return requests.findBySellerIdOrderByCreatedAtDesc(org.getId()).stream()
                .map(q -> toResponse(q, true))
                .toList();
    }

    @Override
    @Transactional
    public QuoteRequestResponse quote(UUID requestId, QuoteCreate r) {
        QuoteRequest q = loadForSeller(requestId);
        if (q.getStatus() != QuoteRequest.Status.OPEN
                && q.getStatus() != QuoteRequest.Status.QUOTED) {
            throw new BusinessException("This request is " + q.getStatus().name().toLowerCase());
        }
        q.getQuotes()
                .forEach(
                        x -> {
                            if (x.getStatus() == Quote.Status.SENT)
                                x.setStatus(Quote.Status.WITHDRAWN);
                        });
        Quote quote =
                Quote.builder()
                        .request(q)
                        .unitPrice(r.getUnitPrice())
                        .quantity(r.getQuantity())
                        .currency(q.getListing().getCurrency())
                        .vatInclusive(r.getVatInclusive() == null || r.getVatInclusive())
                        .leadTimeDays(r.getLeadTimeDays())
                        .validUntil(r.getValidUntil())
                        .notes(MarketQuoteService.trim(r.getNotes(), 4000))
                        .build();
        q.getQuotes().add(0, quote);
        q.setStatus(QuoteRequest.Status.QUOTED);
        q = requests.save(q);
        notifier.quoteSent(q);
        return toResponse(q, true);
    }

    @Override
    @Transactional
    public QuoteRequestResponse decline(UUID requestId, String reason) {
        QuoteRequest q = loadForSeller(requestId);
        if (q.getStatus() == QuoteRequest.Status.ACCEPTED)
            throw new BusinessException("The request was already accepted");
        q.setStatus(QuoteRequest.Status.DECLINED);
        q.setDeclineReason(MarketQuoteService.trim(reason, 500));
        q.getQuotes()
                .forEach(
                        x -> {
                            if (x.getStatus() == Quote.Status.SENT)
                                x.setStatus(Quote.Status.WITHDRAWN);
                        });
        q = requests.save(q);
        notifier.quoteDeclined(q);
        return toResponse(q, true);
    }

    // ------------------------------------------------------------------ internals

    private QuoteRequest load(UUID id) {
        return requests.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("QuoteRequest", id));
    }

    private QuoteRequest loadOwn(UUID id) {
        QuoteRequest q = load(id);
        if (!q.getBuyerUserId().equals(UserContext.getCurrentUserId()))
            throw new ResourceNotFoundException("QuoteRequest", id);
        return q;
    }

    private QuoteRequest loadForSeller(UUID id) {
        QuoteRequest q = load(id);
        if (!isSeller(q))
            throw new ForbiddenOperationException("This request belongs to another seller");
        return q;
    }

    private boolean isSeller(QuoteRequest q) {
        return UserContext.getCurrentUserOrganizationId()
                .map(o -> o.equals(q.getSeller().getId()))
                .orElse(false);
    }

    @Override
    public QuoteRequestResponse toResponse(QuoteRequest q, boolean withBuyer) {
        MarketListing l = q.getListing();
        SellerSummary seller = listingService.toResponse(l, false).getSeller();
        return QuoteRequestResponse.builder()
                .id(q.getId())
                .listing(listingRef(l))
                .seller(seller)
                .buyer(withBuyer ? buyer(q.getBuyerUserId(), q.getBuyerOrgId()) : null)
                .quantity(q.getQuantity())
                .unit(q.getUnit())
                .message(q.getMessage())
                .deliveryRegion(q.getDeliveryRegion())
                .neededBy(q.getNeededBy())
                .status(q.getStatus())
                .declineReason(q.getDeclineReason())
                .expiresAt(q.getExpiresAt())
                .quotes(q.getQuotes().stream().map(MarketQuoteServiceImpl::toQuote).toList())
                .createdAt(q.getCreatedAt())
                .updatedAt(q.getUpdatedAt())
                .build();
    }

    public static QuoteResponse toQuote(Quote x) {
        return QuoteResponse.builder()
                .id(x.getId())
                .requestId(x.getRequest().getId())
                .unitPrice(x.getUnitPrice())
                .quantity(x.getQuantity())
                .total(x.total())
                .currency(x.getCurrency())
                .vatInclusive(x.isVatInclusive())
                .leadTimeDays(x.getLeadTimeDays())
                .validUntil(x.getValidUntil())
                .notes(x.getNotes())
                .status(x.getStatus())
                .expired(x.getStatus() == Quote.Status.SENT && x.isExpired())
                .orderId(x.getOrderId())
                .createdAt(x.getCreatedAt())
                .build();
    }

    public static ListingRef listingRef(MarketListing l) {
        return ListingRef.builder()
                .id(l.getId())
                .slug(l.getSlug())
                .title(l.getTitle())
                .unit(l.getUnit())
                .imageUrl(l.getImages().isEmpty() ? null : l.getImages().get(0).getImageUrl())
                .unitPrice(l.getUnitPrice())
                .currency(l.getCurrency())
                .vatInclusive(l.isVatInclusive())
                .build();
    }

    @Override
    public BuyerSummary buyer(UUID userId, UUID orgId) {
        User u = users.findById(userId).orElse(null);
        return BuyerSummary.builder()
                .userId(userId)
                .name(
                        u == null
                                ? null
                                : ((nz(u.getFirstName()) + " " + nz(u.getLastName())).trim()))
                .email(u == null ? null : u.getEmail())
                .phone(u == null ? null : u.getPhoneNumber())
                .organizationId(orgId)
                .organizationName(
                        u != null && u.getOrganization() != null
                                ? u.getOrganization().getName()
                                : null)
                .build();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
