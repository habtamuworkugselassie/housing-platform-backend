package com.housingplatform.market.api;

import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.property.api.DocumentFileResponses;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Admin view of marketplace orders. */
@RestController
@RequestMapping("/api/v1/admin/market/orders")
@Tag(name = "Admin - Marketplace orders")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminMarketOrderController {

    private final ProductOrderService orders;

    @GetMapping
    public ResponseEntity<Page<ProductOrderResponse>> list(
            @RequestParam(required = false) ProductOrder.Status status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(orders.adminList(status, q, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductOrderResponse> one(@PathVariable UUID id) {
        return ResponseEntity.ok(orders.one(id));
    }

    @PostMapping("/{id}/confirm-payment")
    public ResponseEntity<ProductOrderResponse> confirmPayment(
            @PathVariable UUID id, @RequestBody(required = false) ConfirmPaymentRequest body) {
        return ResponseEntity.ok(
                orders.confirmPayment(
                        id,
                        body == null ? null : body.getReference(),
                        true,
                        body == null ? null : body.getPaidTo()));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ProductOrderResponse> cancel(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(orders.adminCancel(id, body == null ? null : body.getReason()));
    }

    @GetMapping("/{id}/slip")
    public ResponseEntity<Resource> slip(@PathVariable UUID id) {
        return DocumentFileResponses.inline(orders.slip(id));
    }
}
