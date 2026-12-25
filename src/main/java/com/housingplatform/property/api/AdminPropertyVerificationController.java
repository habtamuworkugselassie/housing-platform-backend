package com.housingplatform.property.api;

import com.housingplatform.property.dto.PropertyVerificationResponse;
import com.housingplatform.property.dto.VerificationDecisionRequest;
import com.housingplatform.property.service.PropertyVerificationService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * The reviewers' queue of property verifications. Any admin reviews; only a super admin verifies
 * without the checklist or withdraws a verification.
 */
@RestController
@RequestMapping("/api/v1/admin/property-verifications")
@Tag(name = "Admin - Property verification")
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
@RequiredArgsConstructor
public class AdminPropertyVerificationController {

    private final PropertyVerificationService verifications;

    @GetMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "The queue, searched, filtered and sorted as the table asks")
    public ResponseEntity<Page<PropertyVerificationResponse>> list(
            @RequestParam Map<String, String> params) {
        return ResponseEntity.ok(verifications.adminList(params));
    }

    @GetMapping("/count")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "How many cases wait for a reviewer")
    public ResponseEntity<Map<String, Long>> count() {
        return ResponseEntity.ok(Map.of("waiting", verifications.countWaiting()));
    }

    @GetMapping("/{id}")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "A case with its documents, checklist, same-parcel listings and history")
    public ResponseEntity<PropertyVerificationResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(verifications.adminGet(id));
    }

    @PostMapping("/{id}/start-review")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    public ResponseEntity<PropertyVerificationResponse> startReview(@PathVariable UUID id) {
        return ResponseEntity.ok(verifications.startReview(id));
    }

    @PostMapping("/{id}/request-info")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    public ResponseEntity<PropertyVerificationResponse> requestInfo(
            @PathVariable UUID id, @RequestBody VerificationDecisionRequest request) {
        return ResponseEntity.ok(verifications.requestInfo(id, request.note()));
    }

    @PostMapping("/{id}/verify")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "Verify on the evidence: every point of the checklist confirmed")
    public ResponseEntity<PropertyVerificationResponse> verify(
            @PathVariable UUID id, @RequestBody VerificationDecisionRequest request) {
        return ResponseEntity.ok(verifications.verify(id, request));
    }

    @PostMapping("/{id}/override")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(summary = "Verify by a super admin's decision, with a mandatory reason")
    public ResponseEntity<PropertyVerificationResponse> override(
            @PathVariable UUID id, @RequestBody VerificationDecisionRequest request) {
        return ResponseEntity.ok(verifications.override(id, request));
    }

    @PostMapping("/{id}/reject")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    public ResponseEntity<PropertyVerificationResponse> reject(
            @PathVariable UUID id, @RequestBody VerificationDecisionRequest request) {
        return ResponseEntity.ok(verifications.reject(id, request.note()));
    }

    @PostMapping("/{id}/revoke")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(summary = "Withdraw a verification (super admin)")
    public ResponseEntity<PropertyVerificationResponse> revoke(
            @PathVariable UUID id, @RequestBody VerificationDecisionRequest request) {
        return ResponseEntity.ok(verifications.revoke(id, request.note()));
    }

    @PutMapping("/{id}/notes")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "The reviewers' own notes; never shown to the seller")
    public ResponseEntity<PropertyVerificationResponse> notes(
            @PathVariable UUID id, @RequestBody VerificationDecisionRequest request) {
        return ResponseEntity.ok(verifications.note(id, request.note()));
    }
}
