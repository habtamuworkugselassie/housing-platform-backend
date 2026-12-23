package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.AppDebugDtos.Row;
import com.housingplatform.admin.dto.AppDebugDtos.State;
import com.housingplatform.admin.dto.AppDebugDtos.Switch;
import com.housingplatform.admin.service.AppDebugService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/app-debug")
@Tag(
        name = "App debugging (admin)",
        description = "Switch the app's debugging and read what phones reported")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminAppDebugController {

    private final AppDebugService debug;

    @GetMapping
    @Operation(summary = "Whether debugging is on and how many reports are kept")
    public ResponseEntity<State> state() {
        return ResponseEntity.ok(debug.state());
    }

    @PutMapping
    @Operation(summary = "Switch the app's debugging on or off")
    public ResponseEntity<State> switchTo(@Valid @RequestBody Switch body) {
        return ResponseEntity.ok(debug.switchTo(body.on()));
    }

    @GetMapping("/failures")
    @Operation(summary = "What phones reported, newest first")
    public ResponseEntity<Page<Row>> failures(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "kind", required = false) String kind,
            @PageableDefault(size = 20, sort = "occurredAt", direction = Sort.Direction.DESC)
                    Pageable pageable) {
        return ResponseEntity.ok(debug.failures(q, kind, pageable));
    }

    @DeleteMapping("/failures")
    @Operation(summary = "Remove every report")
    public ResponseEntity<State> clear() {
        return ResponseEntity.ok(debug.clear());
    }
}
