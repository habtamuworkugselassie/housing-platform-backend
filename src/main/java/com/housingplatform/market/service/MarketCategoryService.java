package com.housingplatform.market.service;

import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.dto.MarketDtos.AttributeDef;
import com.housingplatform.market.dto.MarketDtos.CategoryRequest;
import com.housingplatform.market.dto.MarketDtos.CategoryResponse;
import java.util.*;

public interface MarketCategoryService {

    /** Creates missing groups and categories and fills schemas on migrated rows that have none. */
    void seedIfMissing();

    List<CategoryResponse> tree(boolean includeInactive);

    MarketCategory load(UUID id);

    MarketCategory loadBySlug(String slug);

    List<AttributeDef> schemaOf(MarketCategory c);

    CategoryResponse create(CategoryRequest r);

    CategoryResponse update(UUID id, CategoryRequest r);

    void delete(UUID id);

    CategoryResponse toResponse(MarketCategory c, boolean withCounts);

    static String slugOf(String s) {
        String slug =
                s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return slug.length() > 100 ? slug.substring(0, 100) : slug;
    }
}
