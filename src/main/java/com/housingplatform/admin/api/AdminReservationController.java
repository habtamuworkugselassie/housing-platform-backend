package com.housingplatform.admin.api;

import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos.AdminRow;
import com.housingplatform.reservation.dto.ReservationDtos.AdminUpdate;
import com.housingplatform.reservation.dto.ReservationDtos.Pipeline;
import com.housingplatform.reservation.service.ReservationService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/sponsorship-reservations")
@Tag(name = "Admin - Sponsorship reservations", description = "The sponsor sales pipeline")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminReservationController {

    private final ReservationService service;
    private final com.housingplatform.reservation.service.BoothService boothService;
    private final com.housingplatform.reservation.service.ExhibitorProvisioningService provisioning;
    private final com.housingplatform.reservation.service.ReservationOrganizationLinker linker;
    private final com.housingplatform.reservation.service.ApplicationReservationService
            applicationReservations;
    private final com.housingplatform.reservation.service.AgreementPdfService agreementPdf;

    @GetMapping("/booths")
    @Operation(summary = "Every booth with who holds it")
    public ResponseEntity<
                    java.util.List<com.housingplatform.reservation.dto.ReservationDtos.BoothView>>
            booths() {
        return ResponseEntity.ok(boothService.list());
    }

    @PutMapping("/booths/prices")
    @Operation(
            summary = "Set the price of every booth of a type at once",
            description =
                    "Body: {\"STANDARD\": 250000, \"CORNER\": 300000, \"PREMIUM\": 450000}; omitted types keep their price. Returns booths changed per type.")
    public ResponseEntity<java.util.Map<String, Integer>> setBoothPrices(
            @RequestBody java.util.Map<String, java.math.BigDecimal> body) {
        java.util.Map<com.housingplatform.reservation.domain.Booth.Type, java.math.BigDecimal>
                prices =
                        new java.util.EnumMap<>(
                                com.housingplatform.reservation.domain.Booth.Type.class);
        for (var e : body.entrySet()) {
            if (e.getValue() == null) continue;
            prices.put(
                    com.housingplatform.reservation.domain.Booth.Type.valueOf(
                            e.getKey().trim().toUpperCase(java.util.Locale.ROOT)),
                    e.getValue());
        }
        return ResponseEntity.ok(boothService.setPricesByType(prices));
    }

    @PatchMapping("/booths")
    @Operation(summary = "Apply one change (status, type, price, notes) to several booths")
    public ResponseEntity<
                    java.util.List<com.housingplatform.reservation.dto.ReservationDtos.BoothView>>
            updateBooths(
                    @RequestBody
                            com.housingplatform.reservation.dto.ReservationDtos.BoothBulkUpdate
                                    body) {
        com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate u =
                new com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate();
        u.setStatus(body.getStatus());
        u.setBoothType(body.getBoothType());
        u.setPriceEtb(body.getPriceEtb());
        u.setNotes(body.getNotes());
        return ResponseEntity.ok(boothService.updateMany(body.getCodes(), u));
    }

    @PatchMapping("/booths/{code}")
    @Operation(summary = "Change a booth's status, type or notes")
    public ResponseEntity<com.housingplatform.reservation.dto.ReservationDtos.BoothView>
            updateBooth(
                    @PathVariable String code,
                    @RequestBody
                            com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate body) {
        return ResponseEntity.ok(boothService.update(code, body));
    }

    @PutMapping("/{id}/booths")
    @Operation(summary = "Assign (replace) the booths held by a reservation")
    public ResponseEntity<AdminRow> assignBooths(
            @PathVariable UUID id,
            @RequestBody com.housingplatform.reservation.dto.ReservationDtos.BoothAssign body) {
        return ResponseEntity.ok(service.assignBooths(id, body.getCodes()));
    }

    @GetMapping("/pipeline")
    @Operation(summary = "Counts and ETB totals per status")
    public ResponseEntity<Pipeline> pipeline() {
        return ResponseEntity.ok(service.pipeline());
    }

    @GetMapping
    @Operation(summary = "Search reservations")
    public ResponseEntity<Page<AdminRow>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) SponsorshipReservation.Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(
                service.search(q, status, PageRequest.of(page, Math.min(size, 200))));
    }

    @PostMapping
    @Operation(summary = "Enter a reservation taken by phone, email or in person")
    public ResponseEntity<AdminRow> create(
            @jakarta.validation.Valid @RequestBody
                    com.housingplatform.reservation.dto.ReservationDtos.AdminCreate body,
            java.security.Principal principal) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(service.createManual(body, principal == null ? null : principal.getName()));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update status, amount paid, notes, owner or booth")
    public ResponseEntity<AdminRow> update(@PathVariable UUID id, @RequestBody AdminUpdate body) {
        return ResponseEntity.ok(service.update(id, body));
    }

    @PostMapping("/{id}/send-agreement")
    @Operation(summary = "Email the agreement, package sheet and bank details again")
    public ResponseEntity<Void> sendAgreement(@PathVariable UUID id) {
        service.sendAgreement(id);
        return ResponseEntity.accepted().build();
    }

    @GetMapping(value = "/{id}/agreement.pdf", produces = "application/pdf")
    @Operation(summary = "Download the filled participation agreement (lang=en|am)")
    public ResponseEntity<byte[]> agreement(
            @PathVariable UUID id,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "en")
                    String lang) {
        boolean am = "am".equalsIgnoreCase(lang);
        com.housingplatform.reservation.domain.SponsorshipReservation r = service.loadForAdmin(id);
        String name =
                (am ? "exhibitor-agreement-am-" : "exhibitor-agreement-en-")
                        + r.getReference()
                        + ".pdf";
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .body(agreementPdf.render(r, am));
    }

    @GetMapping("/organization/{organizationId}")
    @io.swagger.v3.oas.annotations.Operation(
            summary = "Expo pipeline of one organization: its leads and reservations")
    public ResponseEntity<com.housingplatform.reservation.dto.ReservationDtos.OrganizationExpo>
            byOrganization(@PathVariable UUID organizationId) {
        return ResponseEntity.ok(service.expoFor(organizationId));
    }

    @PostMapping("/link-organizations")
    @io.swagger.v3.oas.annotations.Operation(
            summary = "Attach an organization to every reservation that still has none")
    public ResponseEntity<java.util.Map<String, Integer>> linkOrganizations() {
        int orgs = linker.linkAllMissing();
        int leads = linker.linkAllMissingLeads();
        return ResponseEntity.ok(java.util.Map.of("linked", orgs, "leads", leads));
    }

    @PostMapping("/link-applications")
    @io.swagger.v3.oas.annotations.Operation(
            summary = "Give a reservation to every granted sponsorship application that has none")
    public ResponseEntity<java.util.Map<String, Integer>> linkApplications() {
        return ResponseEntity.ok(java.util.Map.of("linked", applicationReservations.backfill()));
    }

    @PostMapping("/{id}/exhibitor-account")
    @io.swagger.v3.oas.annotations.Operation(
            summary = "Create (or re-invite) the exhibitor account for a paid reservation")
    public ResponseEntity<AdminRow> exhibitorAccount(@PathVariable UUID id) {
        return ResponseEntity.ok(provisioning.provision(id, true));
    }

    @PostMapping("/{id}/remind")
    @Operation(summary = "Send a reminder now")
    public ResponseEntity<AdminRow> remind(@PathVariable UUID id) {
        return ResponseEntity.ok(service.remind(id));
    }
}
