package com.housingplatform.market.api;

import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.dto.MarketDtos.*;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/market")
@Tag(name = "Admin - Marketplace", description = "Categories and listing moderation")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminMarketController {

    private final MarketCategoryService categoryService;
    private final MarketListingService listingService;
    private final com.housingplatform.market.service.MarketSampleDataService sampleData;

    @GetMapping("/categories")
    public ResponseEntity<List<CategoryResponse>> categories() {
        return ResponseEntity.ok(categoryService.tree(true));
    }

    @PostMapping("/categories")
    public ResponseEntity<CategoryResponse> createCategory(
            @Valid @RequestBody CategoryRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(categoryService.create(body));
    }

    @PutMapping("/categories/{id}")
    public ResponseEntity<CategoryResponse> updateCategory(
            @PathVariable UUID id, @RequestBody CategoryRequest body) {
        return ResponseEntity.ok(categoryService.update(id, body));
    }

    @DeleteMapping("/categories/{id}")
    public ResponseEntity<Void> deleteCategory(@PathVariable UUID id) {
        categoryService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/listings")
    public ResponseEntity<Page<ListingResponse>> listings(
            @RequestParam(required = false) MarketListing.Status status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(listingService.adminList(status, q, page, size));
    }

    @PostMapping("/listings")
    @Operation(summary = "Create a listing on behalf of an organization")
    public ResponseEntity<ListingResponse> createListing(@Valid @RequestBody ListingRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(listingService.createForOrganization(body));
    }

    @PostMapping("/listings/{id}/approve")
    public ResponseEntity<ListingResponse> approve(
            @PathVariable UUID id, @RequestBody(required = false) ModerationRequest body) {
        return ResponseEntity.ok(listingService.approve(id, body));
    }

    @PostMapping("/listings/{id}/reject")
    public ResponseEntity<ListingResponse> reject(
            @PathVariable UUID id, @RequestBody(required = false) ModerationRequest body) {
        return ResponseEntity.ok(listingService.reject(id, body));
    }

    @PostMapping("/listings/{id}/feature")
    public ResponseEntity<ListingResponse> feature(
            @PathVariable UUID id, @RequestParam boolean featured) {
        return ResponseEntity.ok(listingService.feature(id, featured));
    }

    @PutMapping("/listings/{id}")
    public ResponseEntity<ListingResponse> edit(
            @PathVariable UUID id, @RequestBody ListingRequest body) {
        return ResponseEntity.ok(listingService.update(id, body));
    }

    @GetMapping("/sample-data")
    public ResponseEntity<Map<String, Boolean>> sampleDataPresent() {
        return ResponseEntity.ok(Map.of("present", sampleData.present()));
    }

    @PostMapping("/sample-data")
    public ResponseEntity<com.housingplatform.market.service.MarketSampleDataService.Summary>
            seedSampleData() {
        return ResponseEntity.ok(sampleData.seed());
    }

    @PostMapping("/sample-data/developer")
    public ResponseEntity<
                    com.housingplatform.market.service.MarketSampleDataService.DeveloperSummary>
            seedDeveloperSampleData() {
        return ResponseEntity.ok(sampleData.seedDeveloper());
    }

    @GetMapping("/sample-data/developer")
    public ResponseEntity<Map<String, Boolean>> developerSampleDataPresent() {
        return ResponseEntity.ok(Map.of("present", sampleData.developerDemoPresent()));
    }

    @DeleteMapping("/sample-data")
    public ResponseEntity<com.housingplatform.market.service.MarketSampleDataService.Summary>
            removeSampleData() {
        return ResponseEntity.ok(sampleData.remove());
    }
}
