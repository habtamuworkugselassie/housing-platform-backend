package com.housingplatform.purchase.service;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.service.PaymentReferenceOwner;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.purchase.dto.DepositCheckoutResponse;
import com.housingplatform.purchase.dto.PurchaseDepositResponse;
import com.housingplatform.purchase.dto.PurchaseOrderActor;
import com.housingplatform.purchase.dto.PurchasePreviewResponse;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Reservation deposit paid by the buyer to the provider through Chapa's hosted checkout.
 *
 * <p>Lifecycle: issued when the order is placed (DUE; orders placed before that change get it on
 * seller acceptance) → buyer starts a checkout (PENDING) → the provider's webhook or the buyer's
 * return confirms it (PAID / FAILED). Closing the order cancels an unpaid deposit and flags a paid
 * one for refund.
 */
public interface PurchaseDepositService extends PaymentReferenceOwner {

    // ---- order workflow hooks (same transaction as the order)

    /** Creates the DUE deposit for the order; no-op when deposits are disabled or one exists. */
    default void issueForOrder(PropertyPurchaseOrder order) {
        issueForOrder(order, null, null);
    }

    /**
     * As above, remembering how the buyer wants to pay. A {@code payCurrency} of USD on an ETB
     * order converts the deposit at the configured rate (card only).
     */
    void issueForOrder(
            PropertyPurchaseOrder order, PaymentChannel preferredMethod, Currency payCurrency);

    /** What a deposit on this price would be, for the order preview; null when disabled. */
    default PurchasePreviewResponse.DepositQuote quote(BigDecimal price, Currency currency) {
        return quote(price, currency, null);
    }

    /** As above, in {@code payCurrency} when the buyer switches an ETB deposit to USD. */
    PurchasePreviewResponse.DepositQuote quote(
            BigDecimal price, Currency currency, Currency payCurrency);

    /** Cancels an unpaid deposit or flags a paid one for refund when the order closes. */
    void onOrderClosed(PropertyPurchaseOrder order, String reason);

    /**
     * As above for an order the buyer cancelled: a paid deposit goes back only as far as the
     * cancellation terms allow. A null {@code outcome} refunds in full.
     */
    default void onOrderClosed(
            PropertyPurchaseOrder order, String reason, CancellationOutcome outcome) {
        onOrderClosed(order, reason);
    }

    /** True when the order requires a deposit that is neither paid nor waived. */
    boolean blocksCompletion(PropertyPurchaseOrder order);

    // ---- buyer

    PurchaseDepositResponse get(PurchaseOrderActor actor, UUID orderId);

    /**
     * Starts (or restarts after a failure) a hosted checkout and returns where to send the buyer.
     */
    default DepositCheckoutResponse startCheckout(PurchaseOrderActor buyer, UUID orderId) {
        return startCheckout(buyer, orderId, null);
    }

    /** As above; a non-null {@code method} replaces the one picked when the order was placed. */
    DepositCheckoutResponse startCheckout(
            PurchaseOrderActor buyer, UUID orderId, PaymentChannel method);

    /**
     * Called when the buyer returns from the provider: confirms the result through the verify API.
     */
    PurchaseDepositResponse confirm(PurchaseOrderActor buyer, UUID orderId);

    // ---- provider

    // ---- admin

    PurchaseDepositResponse waive(UUID adminUserId, UUID orderId, String reason);

    PurchaseDepositResponse markRefunded(UUID adminUserId, UUID orderId, String refundReference);

    PurchaseDepositResponse toResponse(PropertyPurchaseOrder order);
}
