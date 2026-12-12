package com.housingplatform.market.service;

import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import java.util.List;
import java.util.UUID;

/** Request-for-quote cycle: buyer asks, seller quotes or declines, buyer accepts into an order. */
public interface MarketQuoteService {

    QuoteRequestResponse create(QuoteRequestCreate r);

    List<QuoteRequestResponse> mine();

    QuoteRequestResponse one(UUID id);

    QuoteRequestResponse cancel(UUID id);

    /** Accepts one of the seller's quotes and places the order it describes. */
    ProductOrderResponse accept(UUID requestId, UUID quoteId, ProductOrderCreate details);

    List<QuoteRequestResponse> inbox();

    QuoteRequestResponse quote(UUID requestId, QuoteCreate r);

    QuoteRequestResponse decline(UUID requestId, String reason);

    QuoteRequestResponse toResponse(QuoteRequest q, boolean withBuyer);

    BuyerSummary buyer(UUID userId, UUID orgId);

    static String trim(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
