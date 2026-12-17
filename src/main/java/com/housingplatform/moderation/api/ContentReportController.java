package com.housingplatform.moderation.api;

import com.housingplatform.moderation.dto.ContentReportRequest;
import com.housingplatform.moderation.service.ContentReportService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports", description = "Report content that should not be on the platform")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class ContentReportController {

    private final ContentReportService service;

    @PostMapping
    @Operation(
            summary = "Report a review, broadcast, listing or company",
            description = "Open to everyone, signed in or not. An admin reviews every report.")
    public ResponseEntity<Void> submit(@Valid @RequestBody ContentReportRequest request) {
        service.submit(request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }
}
