package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.EtradeBusinessDetails;
import com.housingplatform.admin.dto.EtradeOrganizationVerification;
import com.housingplatform.admin.service.EtradeBusinessService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What an admin checks on eTrade (the Ministry of Trade's register): a company of ours against its
 * record, or any TIN. Nothing is stored; the outcome is recorded with the organization's document
 * review or the property's verification case.
 */
@RestController
@RequestMapping("/api/v1/admin/etrade")
@Tag(name = "Admin - eTrade", description = "An admin checks a company's registration on eTrade")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminEtradeController {

    private final EtradeBusinessService etradeBusinessService;

    @GetMapping("/organizations/{organizationId}/verification")
    @Operation(
            summary = "Check an organization against eTrade",
            description =
                    "Looks up the organization's declared TIN and reports whether its name, licence number"
                            + " and registration number match the record and whether a licence is valid"
                            + " today. 502 when eTrade cannot be reached.")
    public ResponseEntity<EtradeOrganizationVerification> verifyOrganization(
            @PathVariable UUID organizationId) {
        return ResponseEntity.ok(etradeBusinessService.verifyOrganization(organizationId));
    }

    @GetMapping("/businesses/{tin}")
    @Operation(
            summary = "Look up any business on eTrade by TIN",
            description =
                    "400 for a malformed TIN, 404 when eTrade has no record, 502 when it cannot be reached.")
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
