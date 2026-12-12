package com.housingplatform.admin.api;

import com.housingplatform.exhibition.dto.AdminExhibitionInterestResponse;
import com.housingplatform.exhibition.service.AdminExhibitionInterestService;
import com.housingplatform.identity.dto.ProvisionOrganizationPrimaryUserRequest;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/exhibition-interests")
@Tag(
        name = "Admin — Exhibition",
        description = "Admin listing of exhibition interest registrations")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminExhibitionInterestController {

    private final AdminExhibitionInterestService adminExhibitionInterestService;

    @GetMapping
    @Operation(
            summary = "List exhibition interest registrations",
            description =
                    "Paginated list of exhibition leads (exhibitor/visitor, optional package, linked organization). Admin only.")
    public ResponseEntity<Page<AdminExhibitionInterestResponse>> list(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
                    Pageable pageable,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String q,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String type) {
        return ResponseEntity.ok(adminExhibitionInterestService.list(pageable, q, type));
    }

    @org.springframework.web.bind.annotation.PostMapping("/{id}/invite-to-reserve")
    @Operation(
            summary = "Email the lead a link to reserve a package",
            description = "Package, organization and contact are prefilled in the link.")
    public ResponseEntity<AdminExhibitionInterestResponse> inviteToReserve(@PathVariable UUID id) {
        return ResponseEntity.ok(adminExhibitionInterestService.inviteToReserve(id));
    }

    @PutMapping("/{id}/verify-contact")
    @Operation(
            summary = "Verify exhibition lead and provision organization primary user",
            description =
                    "Creates the organization's primary contact user with the password set by the admin (same "
                            + "email as the registration). For REAL_ESTATE_COMPANY, also creates a super-agent "
                            + "record. Idempotent if a primary user already exists (only marks contact verified). "
                            + "Then approve the organization from the Exhibition Leads flow as before.")
    public ResponseEntity<AdminExhibitionInterestResponse> verifyContact(
            @PathVariable UUID id,
            @Valid @RequestBody ProvisionOrganizationPrimaryUserRequest body) {
        return ResponseEntity.ok(adminExhibitionInterestService.verifyContact(id, body));
    }
}
