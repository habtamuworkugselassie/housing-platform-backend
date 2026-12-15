package com.housingplatform.market.api;

import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.service.BoqOrderService;
import com.housingplatform.market.service.MarketQuoteService;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.property.api.DocumentFileResponses;
import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.shared.domain.TransferRecipient;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Buyer side of the marketplace: quote requests and product orders. Any signed-in user. */
@RestController
@RequestMapping("/api/v1/market")
@Tag(name = "Marketplace - Buyer", description = "Quote requests and product orders")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class MarketOrderController {

    private final MarketQuoteService quotes;
    private final ProductOrderService orders;
    private final BoqOrderService boqOrders;

    // ---- quotes

    @PostMapping("/quotes")
    @Operation(summary = "Ask the seller of a listing for a quote")
    public ResponseEntity<QuoteRequestResponse> requestQuote(
            @Valid @RequestBody QuoteRequestCreate body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(quotes.create(body));
    }

    @GetMapping("/quotes")
    public ResponseEntity<List<QuoteRequestResponse>> myQuotes() {
        return ResponseEntity.ok(quotes.mine());
    }

    @GetMapping("/quotes/{id}")
    public ResponseEntity<QuoteRequestResponse> quote(@PathVariable UUID id) {
        return ResponseEntity.ok(quotes.one(id));
    }

    @PostMapping("/quotes/{id}/cancel")
    public ResponseEntity<QuoteRequestResponse> cancelQuote(@PathVariable UUID id) {
        return ResponseEntity.ok(quotes.cancel(id));
    }

    @PostMapping("/quotes/{id}/accept/{quoteId}")
    @Operation(summary = "Accept a quote and place the order it describes")
    public ResponseEntity<ProductOrderResponse> acceptQuote(
            @PathVariable UUID id,
            @PathVariable UUID quoteId,
            @Valid @RequestBody ProductOrderCreate body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(quotes.accept(id, quoteId, body));
    }

    // ---- orders

    @PostMapping("/orders")
    @Operation(summary = "Place an order for a listing with a fixed price")
    public ResponseEntity<ProductOrderResponse> place(@Valid @RequestBody ProductOrderCreate body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(orders.place(body));
    }

    @GetMapping("/orders/projects")
    @Operation(summary = "Orders placed for every construction project the caller can access")
    public ResponseEntity<List<ProductOrderResponse>> myProjectOrders() {
        return ResponseEntity.ok(orders.forMyProjects());
    }

    @GetMapping("/orders/projects/stock")
    @Operation(summary = "Site stock per project and product from supplier orders")
    public ResponseEntity<List<ProjectStockRow>> projectStock() {
        return ResponseEntity.ok(orders.projectStock());
    }

    @GetMapping("/orders/project/{projectId}")
    @Operation(summary = "Orders placed for a construction project")
    public ResponseEntity<List<ProductOrderResponse>> projectOrders(@PathVariable UUID projectId) {
        return ResponseEntity.ok(orders.forProject(projectId));
    }

    @GetMapping("/orders")
    public ResponseEntity<List<ProductOrderResponse>> myOrders() {
        return ResponseEntity.ok(orders.mine());
    }

    @PostMapping("/orders/from-boq")
    @Operation(
            summary = "Order bill-of-quantities lines from their suppliers, one order per supplier")
    public ResponseEntity<BoqOrderResponse> fromBoq(@Valid @RequestBody BoqOrderRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(boqOrders.order(body));
    }

    @GetMapping("/orders/{id}")
    public ResponseEntity<ProductOrderResponse> order(@PathVariable UUID id) {
        return ResponseEntity.ok(orders.one(id));
    }

    @PostMapping("/orders/{id}/cancel")
    public ResponseEntity<ProductOrderResponse> cancel(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(orders.cancel(id, body == null ? null : body.getReason()));
    }

    @GetMapping("/orders/{id}/cancellation-preview")
    @Operation(summary = "What the buyer gets back by cancelling now; nothing is changed")
    public ResponseEntity<CancellationOutcome> cancellationPreview(@PathVariable UUID id) {
        return ResponseEntity.ok(orders.cancellationPreview(id));
    }

    @PostMapping("/orders/{id}/return")
    @Operation(summary = "Buyer asks to return delivered goods, within the seller's return window")
    public ResponseEntity<ProductOrderResponse> requestReturn(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(orders.requestReturn(id, body == null ? null : body.getReason()));
    }

    @PostMapping("/orders/{id}/dispute")
    @Operation(summary = "Buyer or seller opens a dispute on a delivered order")
    public ResponseEntity<ProductOrderResponse> dispute(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(orders.openDispute(id, body == null ? null : body.getReason()));
    }

    @PostMapping("/orders/{id}/refund-account")
    @Operation(summary = "Buyer says where a refund should be sent")
    public ResponseEntity<ProductOrderResponse> refundAccount(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(
                orders.setRefundAccount(id, body == null ? null : body.getReason()));
    }

    @PostMapping("/orders/{id}/checkout")
    @Operation(summary = "Start (or resume) the online payment; returns the provider checkout URL")
    public ResponseEntity<CheckoutResponse> checkout(
            @PathVariable UUID id, @RequestParam(required = false) PaymentChannel method) {
        return ResponseEntity.ok(orders.checkout(id, method));
    }

    @PostMapping("/orders/{id}/confirm-payment")
    @Operation(summary = "After returning from the provider: verify and apply the payment")
    public ResponseEntity<ProductOrderResponse> confirmPayment(@PathVariable UUID id) {
        return ResponseEntity.ok(orders.confirmOnline(id));
    }

    @PostMapping(value = "/orders/{id}/slip", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload the bank transfer receipt and say whose account it went to")
    public ResponseEntity<ProductOrderResponse> slip(
            @PathVariable UUID id,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) TransferRecipient paidTo) {
        return ResponseEntity.ok(orders.uploadSlip(id, file, reference, paidTo));
    }

    @GetMapping("/orders/{id}/slip")
    public ResponseEntity<Resource> slipFile(@PathVariable UUID id) {
        return DocumentFileResponses.inline(orders.slip(id));
    }

    @PostMapping("/orders/{id}/confirm-delivery")
    public ResponseEntity<ProductOrderResponse> confirmDelivery(
            @PathVariable UUID id, @RequestBody(required = false) NoteRequest body) {
        return ResponseEntity.ok(orders.confirmDelivery(id, body == null ? null : body.getNote()));
    }

    /** Statuses, for filters. */
    @GetMapping("/orders/statuses")
    public ResponseEntity<ProductOrder.Status[]> statuses() {
        return ResponseEntity.ok(ProductOrder.Status.values());
    }
}
