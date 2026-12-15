package com.housingplatform.ledger.api;

import com.housingplatform.ledger.dto.IntegrityReport;
import com.housingplatform.ledger.dto.RepairResult;
import com.housingplatform.ledger.service.LedgerIntegrityService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Whether the ledger misses nothing and adds up, and the way to bring it up to date. */
@RestController
@RequestMapping("/api/v1/admin/ledger/integrity")
@Tag(name = "Admin - Ledger")
@AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
@RequiredArgsConstructor
public class LedgerIntegrityController {

    private final LedgerIntegrityService integrity;

    @GetMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(
            summary = "Check the books",
            description =
                    "Every fact the modules know against the ledger, each balance against its"
                            + " entries, and debits against credits.")
    public ResponseEntity<IntegrityReport> check() {
        return ResponseEntity.ok(integrity.check());
    }

    @PostMapping("/repair")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(
            summary = "Record what is missing",
            description =
                    "Records every fact the modules know and the ledger does not: orders from"
                            + " before the ledger existed, or anything a screen did not report."
                            + " Each fact is recorded once, so it is safe to run again.")
    public ResponseEntity<RepairResult> repair() {
        return ResponseEntity.ok(integrity.repair());
    }
}
