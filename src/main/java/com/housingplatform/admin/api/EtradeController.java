package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.EtradeBusinessDetails;
import com.housingplatform.admin.service.EtradeBusinessService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A company reads its own registration by the TIN it types in its own form. What an admin checks is
 * {@link AdminEtradeController}, under {@code /api/v1/admin/etrade}.
 */
@RestController
@RequestMapping("/api/v1/etrade")
@Tag(
        name = "eTrade",
        description =
                "Ministry of Trade eTrade portal integration: business registration and licence details"
                        + " by TIN")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class EtradeController {

    private final EtradeBusinessService etradeBusinessService;

    @GetMapping("/businesses/{tin}")
    @Operation(
            summary = "Look up a business on eTrade by TIN",
            description =
                    "Returns the trader's registration (name, legal form, registration number, capital,"
                            + " managers) and every business licence under the TIN, as published on"
                            + " https://etrade.gov.et/business-license-checker. 400 for a malformed TIN, 404 when"
                            + " eTrade has no record, 502 when eTrade cannot be reached. Any signed-in user.")
    public ResponseEntity<EtradeBusinessDetails> getBusinessByTin(
            @Parameter(description = "10-digit Tax Identification Number", example = "0081723672")
                    @PathVariable
                    String tin,
            @Parameter(description = "Include managers' photos as base64 data URLs (large)")
                    @RequestParam(defaultValue = "false")
                    boolean includePhotos) {
        return ResponseEntity.ok(etradeBusinessService.getBusinessDetails(tin, includePhotos));
    }
}
