package com.housingplatform.admin.api;

import com.housingplatform.identity.domain.OrganizationJoinRequest;
import com.housingplatform.identity.dto.JoinRequestResponse;
import com.housingplatform.identity.service.OrganizationJoinRequestService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The platform's view of company join requests. A company normally decides its own (at {@code
 * /organizations/{id}/join-requests}); admins step in for a company with no admin account, and
 * approve or decline through those same endpoints. Declined requests are reviewed by a super admin.
 */
@RestController
@RequestMapping("/api/v1/admin/join-requests")
@Tag(name = "Admin join requests", description = "Company join requests across the platform")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminJoinRequestController {

    private final OrganizationJoinRequestService joinRequests;

    @GetMapping
    @Operation(summary = "Every company's pending join requests")
    public ResponseEntity<List<JoinRequestResponse>> pending() {
        return ResponseEntity.ok(joinRequests.listByStatus(OrganizationJoinRequest.Status.PENDING));
    }

    @GetMapping("/declined")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(summary = "Join requests companies declined, for super admin review")
    public ResponseEntity<List<JoinRequestResponse>> declined() {
        return ResponseEntity.ok(
                joinRequests.listByStatus(OrganizationJoinRequest.Status.REJECTED));
    }
}
