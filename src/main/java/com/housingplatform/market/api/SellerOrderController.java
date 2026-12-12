package com.housingplatform.market.api;

import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.service.MarketQuoteService;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.property.api.DocumentFileResponses;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Seller console: quote inbox and order board for the caller's organization. */
@RestController
@RequestMapping("/api/v1/seller")
@Tag(name = "Marketplace - Seller orders", description = "Quotes and orders for your organization")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class SellerOrderController {

    private final MarketQuoteService quotes;
    private final ProductOrderService orders;

    @GetMapping("/quotes")
    public ResponseEntity<List<QuoteRequestResponse>> inbox() {
        return ResponseEntity.ok(quotes.inbox());
    }

    @GetMapping("/quotes/{id}")
    public ResponseEntity<QuoteRequestResponse> one(@PathVariable UUID id) {
        return ResponseEntity.ok(quotes.one(id));
    }

    @PostMapping("/quotes/{id}/quote")
    @Operation(summary = "Send a price for the request (replaces an earlier open quote)")
    public ResponseEntity<QuoteRequestResponse> quote(
            @PathVariable UUID id, @Valid @RequestBody QuoteCreate body) {
        return ResponseEntity.ok(quotes.quote(id, body));
    }

    @PostMapping("/quotes/{id}/decline")
    public ResponseEntity<QuoteRequestResponse> decline(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(quotes.decline(id, body == null ? null : body.getReason()));
    }

    @GetMapping("/orders")
    public ResponseEntity<List<ProductOrderResponse>> board(
            @RequestParam(required = false) ProductOrder.Status status) {
        return ResponseEntity.ok(orders.sellerBoard(status));
    }

    @GetMapping("/orders/stats")
    public ResponseEntity<SellerOrderStats> stats() {
        long open =
                quotes.inbox().stream()
                        .filter(q -> q.getStatus() == QuoteRequest.Status.OPEN)
                        .count();
        return ResponseEntity.ok(orders.sellerStats(open));
    }

    @GetMapping("/orders/{id}")
    public ResponseEntity<ProductOrderResponse> order(@PathVariable UUID id) {
        return ResponseEntity.ok(orders.one(id));
    }

    @PostMapping("/orders/{id}/accept")
    public ResponseEntity<ProductOrderResponse> accept(
            @PathVariable UUID id, @RequestBody(required = false) NoteRequest body) {
        return ResponseEntity.ok(orders.accept(id, body == null ? null : body.getNote()));
    }

    @PostMapping("/orders/{id}/reject")
    public ResponseEntity<ProductOrderResponse> reject(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(orders.reject(id, body == null ? null : body.getReason()));
    }

    @PostMapping("/orders/{id}/return/approve")
    @Operation(summary = "Seller approves a return request")
    public ResponseEntity<ProductOrderResponse> approveReturn(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(
                orders.decideReturn(id, true, body == null ? null : body.getReason()));
    }

    @PostMapping("/orders/{id}/return/decline")
    @Operation(summary = "Seller declines a return request; a reason is required")
    public ResponseEntity<ProductOrderResponse> declineReturn(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(
                orders.decideReturn(id, false, body == null ? null : body.getReason()));
    }

    @PostMapping("/orders/{id}/return/received")
    @Operation(summary = "Seller confirms the returned goods are back; the buyer's refund is owed")
    public ResponseEntity<ProductOrderResponse> returnReceived(@PathVariable UUID id) {
        return ResponseEntity.ok(orders.confirmReturnReceived(id));
    }

    @PostMapping("/orders/{id}/confirm-payment")
    @Operation(summary = "Confirm a bank transfer or cash on delivery")
    public ResponseEntity<ProductOrderResponse> confirmPayment(
            @PathVariable UUID id, @RequestBody(required = false) ConfirmPaymentRequest body) {
        return ResponseEntity.ok(
                orders.confirmPayment(id, body == null ? null : body.getReference(), false));
    }

    @PostMapping("/orders/{id}/dispatch")
    public ResponseEntity<ProductOrderResponse> dispatch(
            @PathVariable UUID id, @RequestBody(required = false) NoteRequest body) {
        return ResponseEntity.ok(orders.dispatch(id, body == null ? null : body.getNote()));
    }

    @GetMapping("/orders/{id}/slip")
    public ResponseEntity<Resource> slip(@PathVariable UUID id) {
        return DocumentFileResponses.inline(orders.slip(id));
    }
}
