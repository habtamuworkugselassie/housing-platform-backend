package com.housingplatform.market.dto;

import com.housingplatform.market.dto.MarketDtos.AttributeDef;
import java.util.List;

public record SeedCategory(
        String slug,
        String nameEn,
        String nameAm,
        String kind,
        String orgTypes,
        String baseUnit,
        boolean tenderable,
        List<AttributeDef> attrs) {}
