package com.housingplatform.ledger.api;

import com.housingplatform.ledger.dto.PayoutAccountInput;
import com.housingplatform.ledger.dto.PayoutAccountResponse;
import com.housingplatform.ledger.dto.SellerPayoutsResponse;
import com.housingplatform.ledger.service.LedgerPayoutService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.security.UserContext;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A seller's own money: what the platform owes their company, what was paid out, and where to. */
@RestController
@RequestMapping("/api/v1/payouts")
@Tag(name = "Payouts")
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
@RequiredArgsConstructor
public class SellerPayoutController {

    private final LedgerPayoutService payouts;

    @GetMapping("/mine")
    @AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
    @Operation(summary = "What my company is owed and has been paid")
    public ResponseEntity<SellerPayoutsResponse> mine() {
        return ResponseEntity.ok(payouts.mine(organization()));
    }

    @PutMapping("/account")
    @AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
    @Operation(summary = "Set the bank account my company is paid out to")
    public ResponseEntity<PayoutAccountResponse> saveAccount(
            @Valid @RequestBody PayoutAccountInput input) {
        return ResponseEntity.ok(payouts.saveAccount(organization(), input));
    }

    private static UUID organization() {
        return UserContext.getCurrentUserOrganizationId()
                .orElseThrow(() -> new BusinessException("Payouts are for accounts of a company"));
    }
}
