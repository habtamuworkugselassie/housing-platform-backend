package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos;
import com.housingplatform.admin.service.ConfirmedSponsorSeedService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/seed")
@Tag(name = "Admin - Seed data", description = "Loading real, researched records")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminSeedController {

    private final ConfirmedSponsorSeedService confirmedSponsors;

    @PostMapping("/confirmed-sponsors")
    @Operation(
            summary = "Load the confirmed sponsors: companies, their offers, reservations, booths",
            description =
                    "Safe to repeat: what is already loaded is left as it is. Sends no email.")
    public ResponseEntity<ConfirmedSponsorSeedDtos.Report> confirmedSponsors() {
        return ResponseEntity.ok(confirmedSponsors.apply());
    }
}
