package com.housingplatform.enquiry.api;

import com.housingplatform.enquiry.domain.ListingEnquiry;
import com.housingplatform.enquiry.dto.ListingEnquiryRequest;
import com.housingplatform.enquiry.dto.ListingEnquiryResponse;
import com.housingplatform.enquiry.dto.UpdateListingEnquiryStatusRequest;
import com.housingplatform.enquiry.service.ListingEnquiryService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/enquiries")
@Tag(name = "Enquiries", description = "Listing enquiry forms (public)")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class ListingEnquiryController {

    private final ListingEnquiryService service;

    @PostMapping
    @Operation(
            summary = "Send an enquiry about a property or organization",
            description =
                    "Public endpoint, no account needed. Stores the lead, emails a receipt to the sender and the enquiry to the listing's company.")
    public ResponseEntity<ListingEnquiryResponse> submit(
            @Valid @RequestBody ListingEnquiryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.submit(request));
    }

    @GetMapping("/received")
    @AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
    @Operation(
            summary = "Enquiries sent to the signed-in user's company",
            description = "Newest first; optionally filter by status.")
    public ResponseEntity<Page<ListingEnquiryResponse>> received(
            @RequestParam(value = "status", required = false) ListingEnquiry.Status status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
                    Pageable pageable) {
        return ResponseEntity.ok(service.received(status, pageable));
    }

    @GetMapping("/received/count")
    @AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
    @Operation(summary = "How many enquiries to the company nobody has answered yet")
    public ResponseEntity<Map<String, Long>> countReceivedNew() {
        return ResponseEntity.ok(Map.of("newCount", service.countReceivedNew()));
    }

    @PutMapping("/received/{id}/status")
    @AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
    @Operation(summary = "The company marks an enquiry as contacted or closed")
    public ResponseEntity<ListingEnquiryResponse> updateReceivedStatus(
            @PathVariable UUID id, @Valid @RequestBody UpdateListingEnquiryStatusRequest body) {
        return ResponseEntity.ok(service.updateReceivedStatus(id, body.getStatus()));
    }

    @GetMapping("/mine")
    @AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
    @Operation(summary = "The enquiries the signed-in user sent")
    public ResponseEntity<Page<ListingEnquiryResponse>> mine(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
                    Pageable pageable) {
        return ResponseEntity.ok(service.mine(pageable));
    }
}
