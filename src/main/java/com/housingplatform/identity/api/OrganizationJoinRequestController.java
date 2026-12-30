package com.housingplatform.identity.api;

import com.housingplatform.identity.dto.JoinRequestDecisionRequest;
import com.housingplatform.identity.dto.JoinRequestResponse;
import com.housingplatform.identity.service.OrganizationJoinRequestService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A company admin's own queue of people asking to join their company. Not a platform-admin feature:
 * the company's own admin (a real-estate super agent or the primary contact) decides, so it is an
 * {@code organizations/**} address, not {@code /admin/**}.
 */
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/join-requests")
@Tag(name = "Company join requests", description = "A company admin approves people joining")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class OrganizationJoinRequestController {

    private final OrganizationJoinRequestService joinRequests;

    @GetMapping
    @Operation(summary = "The company's join requests (pending by default)")
    public ResponseEntity<List<JoinRequestResponse>> list(
            @PathVariable UUID organizationId,
            @RequestParam(name = "pendingOnly", defaultValue = "true") boolean pendingOnly) {
        return ResponseEntity.ok(joinRequests.listForCompany(organizationId, pendingOnly));
    }

    @PostMapping("/{requestId}/approve")
    @Operation(summary = "Approve a pending join request: the applicant becomes an active member")
    public ResponseEntity<JoinRequestResponse> approve(
            @PathVariable UUID organizationId, @PathVariable UUID requestId) {
        return ResponseEntity.ok(joinRequests.approve(requestId));
    }

    @PostMapping("/{requestId}/reject")
    @Operation(summary = "Decline a pending join request: the applicant is unlinked")
    public ResponseEntity<JoinRequestResponse> reject(
            @PathVariable UUID organizationId,
            @PathVariable UUID requestId,
            @RequestBody(required = false) JoinRequestDecisionRequest body) {
        return ResponseEntity.ok(joinRequests.reject(requestId, body == null ? null : body.note()));
    }
}
