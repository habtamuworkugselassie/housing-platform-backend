package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.DisputeResolutionRequest;
import com.housingplatform.admin.dto.OpenDispute;
import com.housingplatform.admin.dto.RefundOwed;
import com.housingplatform.admin.dto.RefundSentRequest;
import com.housingplatform.admin.service.SalesAdminService;
import com.housingplatform.market.dto.MarketOrderDtos.ProductOrderResponse;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.purchase.dto.CancellationTerms;
import com.housingplatform.purchase.dto.PurchaseOrderResponse;
import com.housingplatform.purchase.service.PurchaseOrderService;
import com.housingplatform.purchase.service.SaleCancellationSettings;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the platform team does when a sale is cancelled, returned or disputed, across property
 * orders and marketplace orders: set the cancellation terms, send refunds, settle disputes.
 */
@RestController
@RequestMapping("/api/v1/admin/sales")
@Tag(name = "Admin - Cancellations, refunds and disputes")
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
@RequiredArgsConstructor
public class AdminSalesController {

    private final SaleCancellationSettings cancellationSettings;
    private final SalesAdminService sales;
    private final PurchaseOrderService propertyOrderService;
    private final ProductOrderService productOrders;

    // ------------------------------------------------------------------ terms

    @GetMapping("/cancellation-terms")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(summary = "What a buyer gets back on cancelling, and the cooling-off period")
    public ResponseEntity<CancellationTerms> terms() {
        return ResponseEntity.ok(cancellationSettings.get());
    }

    @PutMapping("/cancellation-terms")
    @AuthPolicyScope(AuthPolicyScope.Policy.SUPER_ADMIN_SECURED)
    @Operation(
            summary = "Set the buyer's refund percentage and the cooling-off period",
            description =
                    "Super admins only. Applies to orders placed from now on; an order keeps the"
                            + " terms it was placed under.")
    public ResponseEntity<CancellationTerms> setTerms(@RequestBody CancellationTerms request) {
        return ResponseEntity.ok(
                cancellationSettings.set(request.buyerRefundPercent(), request.coolingOffDays()));
    }

    // ------------------------------------------------------------------ refunds

    @GetMapping("/refunds")
    @Operation(summary = "Everything owed back to buyers and not yet sent, oldest first")
    public ResponseEntity<List<RefundOwed>> refunds() {
        return ResponseEntity.ok(sales.refundsOwed());
    }

    @PostMapping("/refunds/property-balance/{paymentId}/sent")
    @Operation(summary = "Record that a refunded balance payment was sent back")
    public ResponseEntity<Void> balanceRefundSent(
            @PathVariable UUID paymentId, @RequestBody(required = false) RefundSentRequest body) {
        sales.balanceRefundSent(paymentId, body == null ? null : body.reference());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/refunds/market-order/{orderId}/sent")
    @Operation(summary = "Record that a marketplace order's refund was sent back")
    public ResponseEntity<ProductOrderResponse> marketRefundSent(
            @PathVariable UUID orderId, @RequestBody(required = false) RefundSentRequest body) {
        return ResponseEntity.ok(
                productOrders.markRefunded(orderId, body == null ? null : body.reference()));
    }

    // ------------------------------------------------------------------ disputes

    @GetMapping("/disputes")
    @Operation(summary = "Disputes waiting for a decision, oldest first")
    public ResponseEntity<List<OpenDispute>> disputes() {
        return ResponseEntity.ok(sales.openDisputes());
    }

    @PostMapping("/disputes/property-order/{orderId}/resolve")
    @Operation(summary = "Record the decision on a property order dispute")
    public ResponseEntity<PurchaseOrderResponse> resolvePropertyDispute(
            @PathVariable UUID orderId, @RequestBody DisputeResolutionRequest body) {
        return ResponseEntity.ok(propertyOrderService.resolveDispute(orderId, body.resolution()));
    }

    @PostMapping("/disputes/market-order/{orderId}/resolve")
    @Operation(summary = "Record the decision on a marketplace order dispute, with any refund")
    public ResponseEntity<ProductOrderResponse> resolveMarketDispute(
            @PathVariable UUID orderId, @RequestBody DisputeResolutionRequest body) {
        return ResponseEntity.ok(
                productOrders.resolveDispute(orderId, body.resolution(), body.refundAmount()));
    }
}
