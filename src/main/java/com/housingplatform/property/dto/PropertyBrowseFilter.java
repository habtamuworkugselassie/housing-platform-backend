package com.housingplatform.property.dto;

import java.math.BigDecimal;

/**
 * Optional narrowing a visitor applies to the public property list, applied server-side so the page
 * and total count reflect the whole catalogue, not just the rows already loaded. Any field left
 * null means "any". {@code category} is FOR_SALE or FOR_RENTAL; the bedroom, bathroom and
 * lower-area bounds are minimums; price and area also take an upper bound.
 */
public record PropertyBrowseFilter(
        String category,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Integer minBedrooms,
        Integer minBathrooms,
        Double minArea,
        Double maxArea) {

    public static final PropertyBrowseFilter NONE =
            new PropertyBrowseFilter(null, null, null, null, null, null, null);
}
