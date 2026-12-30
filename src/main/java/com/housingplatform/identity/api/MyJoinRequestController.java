package com.housingplatform.identity.api;

import com.housingplatform.identity.dto.JoinRequestResponse;
import com.housingplatform.identity.service.OrganizationJoinRequestService;
import com.housingplatform.shared.security.UserContext;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's own request to join a company: where it stands, and withdrawing it. */
@RestController
@RequestMapping("/api/v1/join-requests")
@Tag(name = "My join request", description = "The signed-in user's own company join request")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class MyJoinRequestController {

    private final OrganizationJoinRequestService joinRequests;

    @GetMapping("/mine")
    @Operation(summary = "The signed-in user's pending join request, or 204 if none")
    public ResponseEntity<JoinRequestResponse> mine() {
        return joinRequests
                .myPendingRequest(UserContext.getCurrentUserId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{requestId}/withdraw")
    @Operation(summary = "Withdraw the signed-in user's own pending join request")
    public ResponseEntity<Void> withdraw(@PathVariable UUID requestId) {
        joinRequests.withdraw(requestId);
        return ResponseEntity.noContent().build();
    }
}
