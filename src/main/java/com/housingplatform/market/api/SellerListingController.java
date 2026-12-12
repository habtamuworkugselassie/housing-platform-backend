package com.housingplatform.market.api;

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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * Seller console: an organization manages its own products and services. Any signed-in member of a
 * selling organization may use it; the service checks the organization type and ownership.
 */
@RestController
@RequestMapping("/api/v1/seller")
@Tag(name = "Marketplace - Seller", description = "Manage your organization's listings")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class SellerListingController {

    private final MarketListingService listingService;
    private final MarketCategoryService categoryService;

    @GetMapping("/return-policy")
    @Operation(summary = "The caller's organization return policy (no returns by default)")
    public ResponseEntity<ReturnPolicyDto> returnPolicy() {
        return ResponseEntity.ok(listingService.returnPolicy());
    }

    @PutMapping("/return-policy")
    @Operation(summary = "Set the return policy shown on this organization's product pages")
    public ResponseEntity<ReturnPolicyDto> updateReturnPolicy(
            @Valid @RequestBody ReturnPolicyDto body) {
        return ResponseEntity.ok(listingService.updateReturnPolicy(body));
    }

    @GetMapping("/categories")
    @Operation(summary = "Categories the caller's organization may list in")
    public ResponseEntity<List<CategoryResponse>> categories() {
        var org = listingService.sellerOrganization();
        List<CategoryResponse> tree =
                categoryService.tree(false).stream()
                        .map(
                                g -> {
                                    g.setChildren(
                                            g.getChildren().stream()
                                                    .filter(
                                                            c ->
                                                                    c.getAllowedOrgTypes()
                                                                            .contains(
                                                                                    org.getType()))
                                                    .toList());
                                    return g;
                                })
                        .filter(g -> !g.getChildren().isEmpty())
                        .toList();
        return ResponseEntity.ok(tree);
    }

    @GetMapping("/listings")
    public ResponseEntity<List<ListingResponse>> mine() {
        return ResponseEntity.ok(listingService.mine());
    }

    @GetMapping("/listings/{id}")
    public ResponseEntity<ListingResponse> one(@PathVariable UUID id) {
        return ResponseEntity.ok(listingService.mineOne(id));
    }

    @PostMapping("/listings")
    public ResponseEntity<ListingResponse> create(@Valid @RequestBody ListingRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(listingService.create(body));
    }

    @PutMapping("/listings/{id}")
    public ResponseEntity<ListingResponse> update(
            @PathVariable UUID id, @RequestBody ListingRequest body) {
        return ResponseEntity.ok(listingService.update(id, body));
    }

    @PostMapping("/listings/{id}/publish")
    public ResponseEntity<ListingResponse> publish(@PathVariable UUID id) {
        return ResponseEntity.ok(listingService.publish(id));
    }

    @PostMapping("/listings/{id}/pause")
    public ResponseEntity<ListingResponse> pause(@PathVariable UUID id) {
        return ResponseEntity.ok(listingService.pause(id));
    }

    @DeleteMapping("/listings/{id}")
    public ResponseEntity<Void> archive(@PathVariable UUID id) {
        listingService.archive(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/listings/prices")
    @Operation(summary = "Change prices on several listings at once (percentage or absolute)")
    public ResponseEntity<Map<String, Integer>> bulkPrice(@RequestBody BulkPriceRequest body) {
        return ResponseEntity.ok(Map.of("updated", listingService.bulkPrice(body)));
    }

    @PostMapping(value = "/listings/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ListingResponse> addImages(
            @PathVariable UUID id,
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(required = false) List<String> captions) {
        return ResponseEntity.ok(listingService.addImages(id, files, captions));
    }

    @DeleteMapping("/listings/{id}/images/{imageId}")
    public ResponseEntity<ListingResponse> removeImage(
            @PathVariable UUID id, @PathVariable UUID imageId) {
        return ResponseEntity.ok(listingService.removeImage(id, imageId));
    }

    @PostMapping(value = "/listings/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Attach sample designs, drawings or brochures to a listing")
    public ResponseEntity<ListingResponse> addDocuments(
            @PathVariable UUID id,
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "captions", required = false) List<String> captions) {
        return ResponseEntity.ok(listingService.addDocuments(id, files, captions));
    }

    @DeleteMapping("/listings/{id}/documents/{documentId}")
    public ResponseEntity<ListingResponse> removeDocument(
            @PathVariable UUID id, @PathVariable UUID documentId) {
        return ResponseEntity.ok(listingService.removeDocument(id, documentId));
    }
}
