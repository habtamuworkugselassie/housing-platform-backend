package com.housingplatform.market.api;

import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.dto.ListingSearchFilters;
import com.housingplatform.market.dto.MarketDtos.*;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Public, read-only side of the products & services marketplace. */
@RestController
@RequestMapping("/api/v1/market")
@Tag(name = "Marketplace", description = "Products and services listings (public)")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class MarketController {

    private final MarketCategoryService categoryService;
    private final MarketListingService listingService;

    @GetMapping("/categories")
    @Operation(summary = "Category tree with published counts")
    public ResponseEntity<List<CategoryResponse>> categories() {
        return ResponseEntity.ok(categoryService.tree(false));
    }

    @GetMapping("/summary")
    public ResponseEntity<MarketSummary> summary() {
        return ResponseEntity.ok(listingService.summary());
    }

    @GetMapping("/listings")
    @Operation(
            summary = "Search published listings",
            description =
                    "Facets on category attributes are passed as attr.<key>=<value>; several values with |,"
                            + " numeric ranges as min..max. sort: relevance | priceAsc | priceDesc | rating | newest")
    public ResponseEntity<Page<ListingResponse>> search(
            @RequestParam(required = false) MarketCategory.Kind kind,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) BigDecimal priceMin,
            @RequestParam(required = false) BigDecimal priceMax,
            @RequestParam(required = false) Boolean verified,
            @RequestParam(required = false) Boolean inStock,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) UUID organizationId,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "24") int size,
            @RequestParam Map<String, String> all) {
        Map<String, String> attrs = new LinkedHashMap<>();
        all.forEach(
                (k, v) -> {
                    if (k.startsWith("attr.") && k.length() > 5) attrs.put(k.substring(5), v);
                });
        return ResponseEntity.ok(
                listingService.search(
                        new ListingSearchFilters(
                                kind,
                                category,
                                q,
                                priceMin,
                                priceMax,
                                verified,
                                inStock,
                                region,
                                organizationId,
                                attrs,
                                sort),
                        page,
                        size));
    }

    @GetMapping("/listings/{slug}")
    public ResponseEntity<ListingResponse> detail(@PathVariable String slug) {
        return ResponseEntity.ok(listingService.publicDetail(slug));
    }

    @GetMapping("/listings/{id}/price-history")
    public ResponseEntity<List<PricePoint>> priceHistory(@PathVariable UUID id) {
        return ResponseEntity.ok(listingService.priceHistory(id));
    }

    @GetMapping("/listings/compare")
    @Operation(summary = "Side-by-side comparison of up to four listings in one category")
    public ResponseEntity<CompareResponse> compare(@RequestParam List<UUID> ids) {
        return ResponseEntity.ok(listingService.compare(ids));
    }

    @GetMapping("/organizations/{organizationId}/listings")
    public ResponseEntity<List<ListingResponse>> byOrganization(@PathVariable UUID organizationId) {
        return ResponseEntity.ok(listingService.publicByOrganization(organizationId));
    }

    /** Illustrations used by the admin sample data; bundled with the application. */
    @GetMapping(value = "/samples/{name:[a-z-]+}", produces = "image/svg+xml")
    public ResponseEntity<org.springframework.core.io.Resource> sampleImage(
            @PathVariable String name) {
        org.springframework.core.io.Resource r =
                new org.springframework.core.io.ClassPathResource(
                        "market-samples/" + name + ".svg");
        if (!r.exists()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                .cacheControl(
                        org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(7)))
                .body(r);
    }
}
