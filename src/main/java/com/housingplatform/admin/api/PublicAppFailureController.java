package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.AppDebugDtos.Batch;
import com.housingplatform.admin.dto.AppDebugDtos.Receipt;
import com.housingplatform.admin.service.AppDebugService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public/app-failures")
@Tag(name = "App debugging", description = "What failed on a phone, sent by the app itself")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class PublicAppFailureController {

    private final AppDebugService debug;

    @PostMapping
    @Operation(
            summary = "A phone's failures, in one batch",
            description =
                    "Kept only while an admin has debugging switched on; the answer says whether it is.")
    public ResponseEntity<Receipt> receive(@Valid @RequestBody Batch batch) {
        return ResponseEntity.ok(debug.receive(batch));
    }
}
