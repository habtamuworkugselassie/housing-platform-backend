package com.housingplatform.moderation.api;

import com.housingplatform.moderation.domain.ContentReport;
import com.housingplatform.moderation.dto.ContentReportResponse;
import com.housingplatform.moderation.dto.ResolveContentReportRequest;
import com.housingplatform.moderation.service.ContentReportService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/reports")
@Tag(name = "Admin - Reports", description = "Reported content, for an admin to act on")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminContentReportController {

    private final ContentReportService service;

    @GetMapping
    @Operation(summary = "List reports", description = "Newest first; optionally by status.")
    public ResponseEntity<Page<ContentReportResponse>> list(
            @RequestParam(value = "status", required = false) ContentReport.Status status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
                    Pageable pageable) {
        return ResponseEntity.ok(service.adminList(status, pageable));
    }

    @GetMapping("/count")
    @Operation(summary = "Count of reports still open")
    public ResponseEntity<Map<String, Long>> countOpen() {
        return ResponseEntity.ok(Map.of("openCount", service.countOpen()));
    }

    @PutMapping("/{id}/resolve")
    @Operation(summary = "Mark a report resolved, with what was done about it")
    public ResponseEntity<ContentReportResponse> resolve(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ResolveContentReportRequest body) {
        return ResponseEntity.ok(service.resolve(id, body == null ? null : body.getNote()));
    }
}
