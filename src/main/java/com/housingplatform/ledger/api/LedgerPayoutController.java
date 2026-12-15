package com.housingplatform.ledger.api;

import com.housingplatform.ledger.dto.JournalRequestResponse;
import com.housingplatform.ledger.dto.PayableResponse;
import com.housingplatform.ledger.dto.PayoutRequestInput;
import com.housingplatform.ledger.service.LedgerPayoutService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What sellers are owed, and paying it out. A payout is posted when a second person approves. */
@RestController
@RequestMapping("/api/v1/admin/ledger/payouts")
@Tag(name = "Admin - Ledger")
@AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
@RequiredArgsConstructor
public class LedgerPayoutController {

    private final LedgerPayoutService payouts;

    @GetMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Sellers with money owed, and where to send it")
    public ResponseEntity<List<PayableResponse>> payables() {
        return ResponseEntity.ok(payouts.payables());
    }

    @PostMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(
            summary = "Prepare a payout to a seller",
            description =
                    "Refused above what the seller is owed less payouts already waiting. It is"
                            + " posted when a second person approves it under finance entries.")
    public ResponseEntity<JournalRequestResponse> prepare(
            @Valid @RequestBody PayoutRequestInput input) {
        return ResponseEntity.status(HttpStatus.CREATED).body(payouts.prepare(input));
    }
}
