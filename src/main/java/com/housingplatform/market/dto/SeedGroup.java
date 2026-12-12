package com.housingplatform.market.dto;

import java.util.List;

public record SeedGroup(
        String slug,
        String nameEn,
        String nameAm,
        String kind,
        String orgTypes,
        List<SeedCategory> cats) {}
