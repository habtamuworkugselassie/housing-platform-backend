package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.dto.ListingSearchFilters;
import com.housingplatform.market.dto.MarketDtos.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.web.multipart.MultipartFile;

/**
 * Products & services listings: public search and detail, seller self-service, admin moderation.
 * Sellers are members of an organization whose type the category allows; verified organizations
 * publish directly, others go through review.
 */
public interface MarketListingService {

    /** VAT added to a price quoted before VAT, so listings compare like for like. */
    BigDecimal VAT = new BigDecimal("0.15");

    Page<ListingResponse> search(ListingSearchFilters f, int page, int size);

    ListingResponse publicDetail(String slug);

    /**
     * The public listing for crawlers: same visibility rule as {@link #publicDetail}, but not
     * counted as a view.
     */
    ListingResponse seoDetail(String slug);

    boolean existsPublic(String slug);

    List<PricePoint> priceHistory(UUID id);

    CompareResponse compare(List<UUID> ids);

    MarketSummary summary();

    List<ListingResponse> publicByOrganization(UUID organizationId);

    /** The caller's organization, which must be of a selling type and not rejected. */
    Organization sellerOrganization();

    ReturnPolicyDto returnPolicy();

    /** The seller's return policy; "no returns" until they choose otherwise. */
    ReturnPolicyDto updateReturnPolicy(ReturnPolicyDto r);

    List<ListingResponse> mine();

    ListingResponse mineOne(UUID id);

    ListingResponse create(ListingRequest r);

    /** Admin: create a listing on behalf of an organization. Published straight away when asked. */
    ListingResponse createForOrganization(ListingRequest r);

    ListingResponse update(UUID id, ListingRequest r);

    ListingResponse publish(UUID id);

    boolean isSponsored(Organization org);

    ListingResponse pause(UUID id);

    void archive(UUID id);

    int bulkPrice(BulkPriceRequest r);

    ListingResponse addImages(UUID id, List<MultipartFile> files, List<String> captions);

    ListingResponse removeImage(UUID id, UUID imageId);

    /**
     * Sample designs, drawings and brochures. Public like the listing itself: they are the seller's
     * portfolio, not a client's confidential file.
     */
    ListingResponse addDocuments(UUID id, List<MultipartFile> files, List<String> captions);

    ListingResponse removeDocument(UUID id, UUID documentId);

    Page<ListingResponse> adminList(MarketListing.Status status, String q, int page, int size);

    ListingResponse approve(UUID id, ModerationRequest r);

    ListingResponse reject(UUID id, ModerationRequest r);

    ListingResponse feature(UUID id, boolean featured);

    MarketListing load(UUID id);

    ListingResponse toResponse(MarketListing l, boolean full);

    SellerSummary sellerSummary(Organization o);

    /**
     * Unit price, VAT inclusive, per the listing's unit (base-unit conversion is a Phase 2 item).
     */
    static BigDecimal normalisedPrice(MarketListing l) {
        BigDecimal p =
                switch (l.getPriceModel()) {
                    case FIXED, PER_UNIT -> l.getUnitPrice();
                    case RANGE -> l.getPriceFrom();
                    case ON_REQUEST -> null;
                };
        if (p == null) return null;
        if (!l.isVatInclusive()) p = p.multiply(BigDecimal.ONE.add(VAT));
        return p.setScale(2, RoundingMode.HALF_UP);
    }
}
