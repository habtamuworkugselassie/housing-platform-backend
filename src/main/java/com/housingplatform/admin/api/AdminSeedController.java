package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.SeedStatus;
import com.housingplatform.admin.dto.OrganizationPurgeDtos;
import com.housingplatform.admin.service.ConfirmedSponsorSeedService;
import com.housingplatform.admin.service.OrganizationPurgeService;
import com.housingplatform.market.dto.SampleDataSummary;
import com.housingplatform.market.service.MarketSampleDataService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/seed")
@Tag(name = "Admin - Seed data", description = "Loading real, researched records")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminSeedController {

    private final ConfirmedSponsorSeedService confirmedSponsors;
    private final MarketSampleDataService sampleData;
    private final OrganizationPurgeService purge;

    @GetMapping("/confirmed-sponsors")
    @Operation(
            summary = "Which confirmed sponsors are already loaded",
            description =
                    "Reads the confirmed sponsors file and reports each company; changes nothing.")
    public ResponseEntity<SeedStatus> confirmedSponsorsStatus() {
        return ResponseEntity.ok(confirmedSponsors.status());
    }

    @GetMapping("/sample")
    @Operation(
            summary = "Sample data: what is present and what removing it would do",
            description =
                    "Changes nothing. 'kept' lists sample records that stay because a real customer"
                            + " submitted something against them.")
    public ResponseEntity<Map<String, Object>> sample() {
        Map<String, Object> out = new LinkedHashMap<>();
        boolean present = sampleData.present();
        out.put("present", present);
        out.put("developerPresent", present && sampleData.developerDemoPresent());
        out.put("preview", present ? sampleData.preview() : null);
        return ResponseEntity.ok(out);
    }

    @DeleteMapping("/sample")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(
            summary = "Remove all sample data",
            description =
                    "Deletes only records carrying the sample marks. Real organizations (including"
                            + " pending ones), confirmed sponsors and anything a real customer"
                            + " submitted are never deleted.")
    public ResponseEntity<SampleDataSummary> removeSample() {
        return ResponseEntity.ok(sampleData.remove());
    }

    @PostMapping("/confirmed-sponsors")
    @Operation(
            summary = "Load the confirmed sponsors: companies, their offers, reservations, booths",
            description =
                    "Safe to repeat: what is already loaded is left as it is. Sends no email. With"
                            + " approve=true every listed organization still waiting for approval"
                            + " is approved.")
    public ResponseEntity<ConfirmedSponsorSeedDtos.Report> confirmedSponsors(
            @RequestParam(defaultValue = "false") boolean approve) {
        return ResponseEntity.ok(confirmedSponsors.apply(approve));
    }

    @PostMapping(value = "/confirmed-sponsors/excel", consumes = "multipart/form-data")
    @Operation(
            summary = "Load confirmed sponsors from an Excel workbook (.xlsx)",
            description =
                    "Same layout as the template download. Nothing is loaded if any row is wrong;"
                            + " the message names the sheet and row.")
    public ResponseEntity<ConfirmedSponsorSeedDtos.Report> confirmedSponsorsExcel(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            @RequestParam(defaultValue = "false") boolean approve)
            throws java.io.IOException {
        try (java.io.InputStream in = file.getInputStream()) {
            return ResponseEntity.ok(
                    confirmedSponsors.apply(confirmedSponsors.readExcel(in), approve));
        }
    }

    @GetMapping("/confirmed-sponsors/template")
    @Operation(
            summary = "The current confirmed sponsors list as an Excel workbook to edit and upload")
    public ResponseEntity<byte[]> confirmedSponsorsTemplate() {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"confirmed-sponsors.xlsx\"")
                .header(
                        "Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .body(confirmedSponsors.template());
    }

    @GetMapping("/organizations")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(summary = "Organizations a super admin can delete as sample or test data")
    public ResponseEntity<List<OrganizationPurgeDtos.OrgRow>> organizations(
            @RequestParam(required = false) String q) {
        return ResponseEntity.ok(purge.list(q));
    }

    @GetMapping("/organizations/{id}/preview")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(
            summary = "What deleting the organization would remove",
            description =
                    "Every linked record is listed by table with its row count; changes nothing.")
    public ResponseEntity<OrganizationPurgeDtos.Preview> preview(@PathVariable UUID id) {
        return ResponseEntity.ok(purge.preview(id));
    }

    @DeleteMapping("/organizations/{id}")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(
            summary = "Delete an organization and everything linked to it",
            description =
                    "Irreversible. confirmName must be the organization's exact name. Its user accounts are"
                            + " deleted too (administrators are only detached); booths are released.")
    public ResponseEntity<OrganizationPurgeDtos.Result> delete(
            @PathVariable UUID id, @RequestParam String confirmName) {
        return ResponseEntity.ok(purge.purge(id, confirmName));
    }
}
