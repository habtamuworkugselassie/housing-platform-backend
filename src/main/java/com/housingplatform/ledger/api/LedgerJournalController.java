package com.housingplatform.ledger.api;

import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.dto.JournalDecisionRequest;
import com.housingplatform.ledger.dto.JournalRequestInput;
import com.housingplatform.ledger.dto.JournalRequestResponse;
import com.housingplatform.ledger.service.LedgerJournalService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entries finance makes by hand: a provider's payout, a payout to a seller, tax paid over, an
 * offline payment, a correction, a reversal. One person prepares, a different person approves.
 */
@RestController
@RequestMapping("/api/v1/admin/ledger/journal")
@Tag(name = "Admin - Ledger")
@AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
@RequiredArgsConstructor
public class LedgerJournalController {

    private final LedgerJournalService journal;

    @GetMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Finance entries, newest first")
    public ResponseEntity<List<JournalRequestResponse>> list(
            @RequestParam(required = false) JournalStatus status) {
        return ResponseEntity.ok(journal.list(status));
    }

    @PostMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Prepare an entry; it waits for a second person to approve")
    public ResponseEntity<JournalRequestResponse> prepare(
            @Valid @RequestBody JournalRequestInput input) {
        return ResponseEntity.status(HttpStatus.CREATED).body(journal.prepare(input));
    }

    @PostMapping("/{id}/approve")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(
            summary = "Approve and post an entry",
            description = "Refused for the person who prepared it.")
    public ResponseEntity<JournalRequestResponse> approve(
            @PathVariable UUID id, @Valid @RequestBody(required = false) JournalDecisionRequest d) {
        return ResponseEntity.ok(journal.approve(id, d == null ? null : d.note()));
    }

    @PostMapping("/{id}/reject")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Reject an entry, with the reason")
    public ResponseEntity<JournalRequestResponse> reject(
            @PathVariable UUID id, @Valid @RequestBody JournalDecisionRequest d) {
        return ResponseEntity.ok(journal.reject(id, d.note()));
    }

    @PostMapping("/{id}/cancel")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Withdraw an entry you prepared")
    public ResponseEntity<JournalRequestResponse> cancel(@PathVariable UUID id) {
        return ResponseEntity.ok(journal.cancel(id));
    }
}
