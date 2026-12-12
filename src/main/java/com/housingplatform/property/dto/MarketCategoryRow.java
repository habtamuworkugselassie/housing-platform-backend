package com.housingplatform.property.dto;

public record MarketCategoryRow(
        int listingCount,
        int pricedCount,
        Double median,
        Double lowerQuartile,
        Double upperQuartile,
        int measuredCount,
        Double medianPerSqm) {}
