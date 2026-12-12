package com.housingplatform.market.dto;

import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.dto.MarketDtos.*;
import java.math.BigDecimal;
import java.util.*;

public record ListingSearchFilters(
        MarketCategory.Kind kind,
        String category,
        String q,
        BigDecimal priceMin,
        BigDecimal priceMax,
        Boolean verifiedOnly,
        Boolean inStock,
        String region,
        UUID organizationId,
        Map<String, String> attributes,
        String sort) {}
