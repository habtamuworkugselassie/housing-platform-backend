package com.housingplatform.identity.api;

import com.housingplatform.identity.dto.TinChangeDecisionRequest;
import com.housingplatform.identity.dto.TinChangeResponse;
import com.housingplatform.identity.service.OrganizationTinChangeService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The admins' queue of TIN change requests: a verified company's TIN changes only here. */
@RestController
@RequestMapping("/api/v1/admin/organization-tin-changes")
@Tag(name = "Admin - TIN changes", description = "Review of companies' TIN change requests")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminOrganizationTinChangeController {

    private final OrganizationTinChangeService tinChanges;

    @GetMapping
    @Operation(summary = "The queue, searched, filtered and sorted as the table asks")
    public ResponseEntity<Page<TinChangeResponse>> list(@RequestParam Map<String, String> params) {
        return ResponseEntity.ok(tinChanges.adminList(params));
    }

    @GetMapping("/count")
    @Operation(summary = "How many requests wait")
    public ResponseEntity<Map<String, Long>> count() {
        return ResponseEntity.ok(Map.of("waiting", tinChanges.countWaiting()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "A request with the record eTrade returned for the new TIN")
    public ResponseEntity<TinChangeResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(tinChanges.adminGet(id));
    }

    @PostMapping("/{id}/recheck")
    @Operation(summary = "Ask eTrade again and replace the stored record")
    public ResponseEntity<TinChangeResponse> recheck(@PathVariable UUID id) {
        return ResponseEntity.ok(tinChanges.recheck(id));
    }

    @PostMapping("/{id}/approve")
    @Operation(
            summary = "Put the new TIN in force",
            description =
                    "The old TIN's certificate is set aside and the TIN document waits for review again,"
                            + " so the company's verification falls until the new one is checked.")
    public ResponseEntity<TinChangeResponse> approve(
            @PathVariable UUID id,
            @RequestBody(required = false) TinChangeDecisionRequest request) {
        return ResponseEntity.ok(tinChanges.approve(id, request != null ? request.note() : null));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Refuse the change, with a reason the company reads")
    public ResponseEntity<TinChangeResponse> reject(
            @PathVariable UUID id, @RequestBody TinChangeDecisionRequest request) {
        return ResponseEntity.ok(tinChanges.reject(id, request.note()));
    }
}
