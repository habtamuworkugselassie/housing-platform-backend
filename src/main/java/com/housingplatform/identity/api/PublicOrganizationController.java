package com.housingplatform.identity.api;

import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a visitor may read about a company, with no sign-in.
 *
 * <p>The owner's rule (2026-12-22): an address that asks for sign-in is never opened for the public
 * site. What a public page needs gets its own address here, under {@code /api/v1/public}, and the
 * signed-in address stays as it was. It shows what the company's page by id already shows a
 * visitor: {@code OrganizationService} applies the same visibility (an approved company only).
 */
@RestController
@RequestMapping("/api/v1/public/organizations")
@Tag(name = "Public organizations", description = "A company's public page (read-only)")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class PublicOrganizationController {

    private final OrganizationService organizationService;

    @GetMapping("/by-slug/{slug}")
    @Operation(
            summary = "A company by the name in its address",
            description = "The company at /directory/<category>/<slug>.")
    public ResponseEntity<OrganizationResponse> bySlug(@PathVariable String slug) {
        return ResponseEntity.ok(organizationService.getOrganizationBySlug(slug));
    }
}
