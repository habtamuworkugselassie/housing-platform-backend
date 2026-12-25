package com.housingplatform.property.api;

import com.housingplatform.property.dto.PropertyVerificationRequest;
import com.housingplatform.property.dto.PropertyVerificationResponse;
import com.housingplatform.property.service.PropertyVerificationService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** The seller's side of a listing's verification: state the parcel and its owner, send it. */
@RestController
@RequestMapping("/api/v1/properties/{propertyId}/verification")
@Tag(name = "Property verification")
@RequiredArgsConstructor
public class PropertyVerificationController {

    private final PropertyVerificationService verifications;

    @GetMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.REALTOR_SECURED)
    @Operation(summary = "The listing's current verification case (an empty draft when none)")
    public ResponseEntity<PropertyVerificationResponse> current(@PathVariable UUID propertyId) {
        return ResponseEntity.ok(verifications.current(propertyId));
    }

    @PutMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.REALTOR_SECURED)
    @Operation(summary = "Save the parcel and owner details; nothing is sent yet")
    public ResponseEntity<PropertyVerificationResponse> save(
            @PathVariable UUID propertyId,
            @Valid @RequestBody PropertyVerificationRequest request) {
        return ResponseEntity.ok(verifications.save(propertyId, request));
    }

    @PostMapping("/submit")
    @AuthPolicyScope(AuthPolicyScope.Policy.REALTOR_SECURED)
    @Operation(summary = "Send the case to the reviewers with the listing's documents")
    public ResponseEntity<PropertyVerificationResponse> submit(@PathVariable UUID propertyId) {
        return ResponseEntity.ok(verifications.submit(propertyId));
    }
}
