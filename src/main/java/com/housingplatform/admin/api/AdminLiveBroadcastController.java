package com.housingplatform.admin.api;

import com.housingplatform.exhibition.dto.AdminLiveBroadcastResponse;
import com.housingplatform.exhibition.dto.IngressResponse;
import com.housingplatform.exhibition.dto.LiveReportDecision;
import com.housingplatform.exhibition.dto.LiveReportResponse;
import com.housingplatform.exhibition.dto.SimulcastStartRequest;
import com.housingplatform.exhibition.service.LiveBroadcastService;
import com.housingplatform.exhibition.service.LiveReportService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Organizer moderation of live broadcasts: approve / reject go-live requests and cut live streams.
 */
@RestController
@RequestMapping("/api/v1/admin/exhibition/live")
@Tag(name = "Admin - Exhibition", description = "Moderate live broadcasts")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminLiveBroadcastController {

    private final LiveBroadcastService service;
    private final LiveReportService reportService;

    @GetMapping
    @Operation(summary = "List broadcasts", description = "Optionally filter by status.")
    public ResponseEntity<Page<AdminLiveBroadcastResponse>> list(
            @RequestParam(value = "status", required = false) String status,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC)
                    Pageable pageable,
            @RequestParam java.util.Map<String, String> params) {
        Page<AdminLiveBroadcastResponse> page = service.adminList(params);
        var open =
                reportService.openCounts(
                        page.getContent().stream().map(AdminLiveBroadcastResponse::id).toList());
        return ResponseEntity.ok(page.map(b -> b.withOpenReports(open.getOrDefault(b.id(), 0L))));
    }

    @GetMapping("/reports")
    @Operation(
            summary = "Reports from viewers",
            description = "The open reports, or with open=false the latest of every status.")
    public ResponseEntity<List<LiveReportResponse>> reports(
            @RequestParam(value = "open", defaultValue = "true") boolean open) {
        return ResponseEntity.ok(reportService.list(open));
    }

    @PutMapping("/reports/{reportId}")
    @Operation(
            summary = "Close a report",
            description =
                    "Take the broadcast down (ends it and removes its replay) or dismiss the report.")
    public ResponseEntity<LiveReportResponse> decideReport(
            @PathVariable UUID reportId, @Valid @RequestBody LiveReportDecision decision) {
        return ResponseEntity.ok(reportService.decide(reportId, decision));
    }

    @PostMapping("/{id}/ingress")
    @Operation(
            summary = "Provision an ingress (organizer professional camera)",
            description =
                    "Returns RTMP/WHIP connection details to paste into OBS or a hardware encoder.")
    public ResponseEntity<IngressResponse> createIngress(
            @PathVariable UUID id,
            @RequestParam(value = "type", defaultValue = "RTMP") String type) {
        return ResponseEntity.ok(service.createIngress(id, type));
    }

    @PostMapping("/{id}/simulcast")
    @Operation(
            summary = "Start a social simulcast",
            description =
                    "Re-streams a LIVE broadcast to the given RTMP destinations (or all enabled ones) in real time.")
    public ResponseEntity<AdminLiveBroadcastResponse> startSimulcast(
            @PathVariable UUID id, @RequestBody(required = false) SimulcastStartRequest request) {
        return ResponseEntity.ok(
                service.startSimulcast(id, request == null ? null : request.targetIds()));
    }

    @DeleteMapping("/{id}/simulcast")
    @Operation(summary = "Stop the social simulcast")
    public ResponseEntity<AdminLiveBroadcastResponse> stopSimulcast(@PathVariable UUID id) {
        return ResponseEntity.ok(service.stopSimulcast(id));
    }

    @PutMapping("/{id}/approve")
    @Operation(summary = "Approve a go-live request")
    public ResponseEntity<AdminLiveBroadcastResponse> approve(@PathVariable UUID id) {
        return ResponseEntity.ok(service.approve(id));
    }

    @PutMapping("/{id}/reject")
    @Operation(summary = "Reject a go-live request")
    public ResponseEntity<AdminLiveBroadcastResponse> reject(@PathVariable UUID id) {
        return ResponseEntity.ok(service.reject(id));
    }

    @PutMapping("/{id}/end")
    @Operation(summary = "Cut a live broadcast (kill-switch)")
    public ResponseEntity<AdminLiveBroadcastResponse> end(@PathVariable UUID id) {
        return ResponseEntity.ok(service.end(id));
    }
}
