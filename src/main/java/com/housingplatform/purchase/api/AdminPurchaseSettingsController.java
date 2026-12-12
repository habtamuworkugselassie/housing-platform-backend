package com.housingplatform.purchase.api;

import com.housingplatform.purchase.dto.DepositMinimums;
import com.housingplatform.purchase.dto.FeeRates;
import com.housingplatform.purchase.dto.OnlineLimits;
import com.housingplatform.purchase.dto.PurchaseBalanceResponse;
import com.housingplatform.purchase.dto.UsdRate;
import com.housingplatform.purchase.service.DepositPolicy;
import com.housingplatform.purchase.service.OnlinePaymentLimits;
import com.housingplatform.purchase.service.ProviderBankAccountSettings;
import com.housingplatform.purchase.service.PurchaseFeeSettings;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Purchase settings admins change without a redeploy. */
@RestController
@RequestMapping("/api/v1/admin/purchase-settings")
@Tag(name = "Admin - Purchase Orders")
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
@RequiredArgsConstructor
public class AdminPurchaseSettingsController {

    private final DepositPolicy policy;
    private final OnlinePaymentLimits onlineLimits;
    private final PurchaseFeeSettings feeSettings;
    private final ProviderBankAccountSettings bankAccount;

    @GetMapping("/usd-rate")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "Current ETB per USD rate for USD deposits (null = USD off)")
    public ResponseEntity<UsdRate> getUsdRate() {
        return ResponseEntity.ok(new UsdRate(policy.etbPerUsd()));
    }

    @PutMapping("/usd-rate")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Transactional
    @Operation(summary = "Set the ETB per USD rate for USD deposits; null clears it")
    public ResponseEntity<UsdRate> setUsdRate(@Valid @RequestBody UsdRate request) {
        policy.setAdminEtbPerUsd(request.etbPerUsd());
        return ResponseEntity.ok(new UsdRate(policy.etbPerUsd()));
    }

    @GetMapping("/bank-account")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "The provider's bank account for balance transfers (null until set)")
    public ResponseEntity<PurchaseBalanceResponse.BankAccount> getBankAccount() {
        return ResponseEntity.ok(bankAccount.get());
    }

    @PutMapping("/bank-account")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(
            summary = "Set the bank account buyers transfer the balance to; blank fields clear it")
    public ResponseEntity<PurchaseBalanceResponse.BankAccount> setBankAccount(
            @RequestBody PurchaseBalanceResponse.BankAccount request) {
        return ResponseEntity.ok(bankAccount.set(request));
    }

    @GetMapping("/fees")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "Markup % and VAT rate charged to buyers on top of the price")
    public ResponseEntity<FeeRates> getFees() {
        return ResponseEntity.ok(feeSettings.rates());
    }

    @PutMapping("/fees")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(
            summary = "Set the markup % and VAT rate",
            description = "Applies to orders placed from now on; placed orders keep their amounts.")
    public ResponseEntity<FeeRates> setFees(@RequestBody FeeRates request) {
        return ResponseEntity.ok(feeSettings.set(request.markupPercent(), request.vatRate()));
    }

    @GetMapping("/deposit-minimum")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "Minimum reservation deposit per currency (0 = none, percentage only)")
    public ResponseEntity<DepositMinimums> getDepositMinimum() {
        return ResponseEntity.ok(policy.minimums());
    }

    @PutMapping("/deposit-minimum")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Transactional
    @Operation(
            summary = "Set the minimum reservation deposit",
            description =
                    "0 or empty removes the minimum, so the deposit is the percentage of the"
                            + " price alone. Applies to orders placed from now on.")
    public ResponseEntity<DepositMinimums> setDepositMinimum(@RequestBody DepositMinimums request) {
        return ResponseEntity.ok(policy.setAdminMinimums(request.minEtb(), request.minUsd()));
    }

    @GetMapping("/online-limits")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "Maximum amount of one online (Chapa) payment, per currency")
    public ResponseEntity<OnlineLimits> getOnlineLimits() {
        return ResponseEntity.ok(onlineLimits.get());
    }

    @PutMapping("/online-limits")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(
            summary = "Set the maximum per online payment",
            description =
                    "Match Chapa's limits for your account; 0 or empty removes the limit. Deposits"
                            + " are capped at it because a deposit is one payment.")
    public ResponseEntity<OnlineLimits> setOnlineLimits(@RequestBody OnlineLimits request) {
        return ResponseEntity.ok(onlineLimits.set(request.maxEtb(), request.maxUsd()));
    }
}
