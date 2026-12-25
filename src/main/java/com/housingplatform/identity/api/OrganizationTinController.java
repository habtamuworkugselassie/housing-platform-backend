package com.housingplatform.identity.api;

import com.housingplatform.identity.dto.EtradeDocumentsResponse;
import com.housingplatform.identity.dto.TinChangeRequest;
import com.housingplatform.identity.dto.TinChangeResponse;
import com.housingplatform.identity.dto.TinStatusResponse;
import com.housingplatform.identity.service.OrganizationTinChangeService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A company's own TIN: where it stands, asking for a change, and documents from eTrade. */
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}")
@Tag(
        name = "Organization TIN",
        description = "A company's TIN, its change requests, eTrade documents")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class OrganizationTinController {

    private final OrganizationTinChangeService tinChanges;

    @GetMapping("/tin")
    @Operation(summary = "The TIN in force, whether it needs a request to change, and its requests")
    public ResponseEntity<TinStatusResponse> status(@PathVariable UUID organizationId) {
        return ResponseEntity.ok(tinChanges.status(organizationId));
    }

    @PutMapping("/tin")
    @Operation(
            summary = "Write the TIN of a company whose TIN is not verified yet",
            description =
                    "Ten digits. 400 when the company's TIN is already relied on (ask for a change"
                            + " instead) or another company holds it.")
    public ResponseEntity<TinStatusResponse> setTin(
            @PathVariable UUID organizationId, @RequestBody TinChangeRequest request) {
        return ResponseEntity.ok(tinChanges.setTin(organizationId, request.tin()));
    }

    @PostMapping("/tin-changes")
    @Operation(
            summary = "Ask to change a verified company's TIN",
            description =
                    "The active TIN stays. eTrade is asked for the new TIN and its answer is kept with"
                            + " the request (when eTrade is down the request is still made); the admins"
                            + " are told. 400 for a TIN that is not ten digits, the same TIN, no reason,"
                            + " or a request already waiting.")
    public ResponseEntity<TinChangeResponse> request(
            @PathVariable UUID organizationId, @RequestBody TinChangeRequest request) {
        return ResponseEntity.ok(
                tinChanges.request(organizationId, request.tin(), request.reason()));
    }

    @PostMapping("/tin-changes/{changeId}/cancel")
    @Operation(summary = "Withdraw a request that still waits")
    public ResponseEntity<TinChangeResponse> cancel(
            @PathVariable UUID organizationId, @PathVariable UUID changeId) {
        return ResponseEntity.ok(tinChanges.cancel(organizationId, changeId));
    }

    @PostMapping("/etrade-documents")
    @Operation(
            summary = "Write the company's eTrade record as its registration and licence documents",
            description =
                    "Only where the company has none; they wait for an admin's review. 404 when eTrade"
                            + " has no record of the TIN, 502 when it cannot be reached: nothing is"
                            + " stored then.")
    public ResponseEntity<EtradeDocumentsResponse> etradeDocuments(
            @PathVariable UUID organizationId) {
        return ResponseEntity.ok(tinChanges.documentsFromEtrade(organizationId));
    }
}
