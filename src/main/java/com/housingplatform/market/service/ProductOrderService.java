package com.housingplatform.market.service;

import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.ProductOrder.Status;
import com.housingplatform.market.domain.Quote;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.dto.ProjectLine;
import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.service.PaymentReferenceOwner;
import com.housingplatform.property.dto.DocumentFile;
import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.shared.domain.TransferRecipient;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.web.multipart.MultipartFile;

/**
 * Product purchase orders: placed by a buyer against one listing (or an accepted quote), accepted
 * or declined by the seller, paid online through Chapa or by bank transfer, dispatched, and
 * confirmed delivered by the buyer. The platform fee reuses the purchase-order markup and VAT
 * settings.
 */
public interface ProductOrderService extends PaymentReferenceOwner {

    ProductOrderResponse place(ProductOrderCreate r);

    /**
     * Places the lines as orders for a construction project, one order per supplier,
     * all-or-nothing: a line that cannot be ordered rejects the whole request before anything is
     * saved.
     */
    List<ProductOrderResponse> placeForProject(
            UUID projectId, UUID boqId, List<ProjectLine> lines, ProductOrderCreate common);

    /** Orders placed for every construction project the caller can access. */
    List<ProductOrderResponse> forMyProjects();

    /**
     * Site stock per project and product, from supplier orders: received so far and still on the
     * way.
     */
    List<ProjectStockRow> projectStock();

    /** Every order placed for a project the caller can access, newest first. */
    List<ProductOrderResponse> forProject(UUID projectId);

    /** Called by the quote service when the buyer accepts a quote. */
    ProductOrder placeFromQuote(QuoteRequest q, Quote quote, ProductOrderCreate r);

    List<ProductOrderResponse> mine();

    ProductOrderResponse one(UUID id);

    ProductOrderResponse cancel(UUID id, String reason);

    /** What the buyer would get back by cancelling now, without cancelling. */
    CancellationOutcome cancellationPreview(UUID id);

    ProductOrderResponse setRefundAccount(UUID id, String account);

    /**
     * A buyer asks to send delivered goods back. Only products can be returned, only when the
     * seller accepts returns, and only inside the seller's return window counted from delivery.
     */
    ProductOrderResponse requestReturn(UUID id, String reason);

    ProductOrderResponse decideReturn(UUID id, boolean approve, String note);

    /** The seller has the goods back: the buyer is owed everything they paid. */
    ProductOrderResponse confirmReturnReceived(UUID id);

    /** Either side asks an admin to look at an order that was delivered or completed. */
    ProductOrderResponse openDispute(UUID id, String reason);

    /** An admin closes the dispute; a refund amount, when given, becomes owed to the buyer. */
    ProductOrderResponse resolveDispute(UUID id, String resolution, BigDecimal refund);

    /** An admin records that the money owed was sent back. */
    ProductOrderResponse markRefunded(UUID id, String reference);

    List<ProductOrderResponse> refundsOwed();

    List<ProductOrderResponse> openDisputes();

    CheckoutResponse checkout(UUID id, PaymentChannel method);

    /** Called when the buyer returns from Chapa: asks the provider and applies the outcome. */
    ProductOrderResponse confirmOnline(UUID id);

    default ProductOrderResponse uploadSlip(UUID id, MultipartFile slip, String reference) {
        return uploadSlip(id, slip, reference, null);
    }

    /**
     * @param paidTo whose account the buyer sent the money to; the seller when not said
     */
    ProductOrderResponse uploadSlip(
            UUID id, MultipartFile slip, String reference, TransferRecipient paidTo);

    DocumentFile slip(UUID id);

    ProductOrderResponse confirmDelivery(UUID id, String note);

    List<ProductOrderResponse> sellerBoard(Status status);

    SellerOrderStats sellerStats(long openQuotes);

    ProductOrderResponse accept(UUID id, String note);

    ProductOrderResponse reject(UUID id, String reason);

    /** Seller (or admin) confirms a bank transfer or cash on delivery. */
    default ProductOrderResponse confirmPayment(UUID id, String reference, boolean admin) {
        return confirmPayment(id, reference, admin, null);
    }

    /**
     * @param arrivedAt an admin's correction of whose account a bank transfer actually arrived in;
     *     null leaves what the buyer said
     */
    ProductOrderResponse confirmPayment(
            UUID id, String reference, boolean admin, TransferRecipient arrivedAt);

    ProductOrderResponse dispatch(UUID id, String note);

    Page<ProductOrderResponse> adminList(Status status, String q, int page, int size);

    ProductOrderResponse adminCancel(UUID id, String reason);

    ProductOrder load(UUID id);

    ProductOrderResponse toResponse(ProductOrder o);
}
