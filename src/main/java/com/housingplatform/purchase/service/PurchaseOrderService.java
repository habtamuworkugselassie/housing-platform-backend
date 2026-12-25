package com.housingplatform.purchase.service;

import com.housingplatform.loan.domain.LoanApplication;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseOrderStatus;
import com.housingplatform.purchase.dto.AdminPurchaseOrderFilter;
import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.purchase.dto.CreatePurchaseOrderRequest;
import com.housingplatform.purchase.dto.PurchaseOrderActor;
import com.housingplatform.purchase.dto.PurchaseOrderResponse;
import com.housingplatform.purchase.dto.PurchaseOrderStatsResponse;
import com.housingplatform.purchase.dto.PurchasePreviewResponse;
import com.housingplatform.purchase.dto.SignatureEvidence;
import com.housingplatform.purchase.dto.UpdatePurchaseFinancingRequest;
import com.housingplatform.shared.domain.Currency;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PurchaseOrderService {

    default PurchasePreviewResponse preview(
            PurchaseOrderActor buyer, UUID propertyId, Currency currency) {
        return preview(buyer, propertyId, currency, null);
    }

    /** As above; {@code depositCurrency} USD quotes (and renders the terms for) a USD deposit. */
    PurchasePreviewResponse preview(
            PurchaseOrderActor buyer, UUID propertyId, Currency currency, Currency depositCurrency);

    /** Creates the order and signs the Promise to Purchase in one transaction. */
    PurchaseOrderResponse createPurchaseOrder(
            PurchaseOrderActor buyer,
            CreatePurchaseOrderRequest request,
            SignatureEvidence evidence);

    PurchaseOrderResponse getPurchaseOrder(PurchaseOrderActor actor, UUID orderId);

    Page<PurchaseOrderResponse> getMyPurchaseOrders(
            PurchaseOrderActor buyer, PurchaseOrderStatus status, Pageable pageable);

    List<PurchaseOrderResponse> getPurchaseOrdersForProperty(
            PurchaseOrderActor seller, UUID propertyId, PurchaseOrderStatus status);

    Page<PurchaseOrderResponse> getReceivedPurchaseOrders(
            PurchaseOrderActor seller, PurchaseOrderStatus status, Pageable pageable);

    Page<PurchaseOrderResponse> getFinancedPurchaseOrders(
            PurchaseOrderActor banker, PurchaseOrderStatus status, Pageable pageable);

    /** Admin: every order on the platform, newest first, narrowed by the optional filters. */
    Page<PurchaseOrderResponse> searchAll(AdminPurchaseOrderFilter filter, Pageable pageable);

    /**
     * As above for the website's table: its sort, its page and a filter for any field of the order
     * (see {@code TableQuery}), on top of the admin filter.
     */
    Page<PurchaseOrderResponse> searchAll(
            AdminPurchaseOrderFilter filter, java.util.Map<String, String> params);

    /** Admin: counts per status for the overview. */
    PurchaseOrderStatsResponse adminStats();

    PurchaseOrderResponse updateFinancing(
            PurchaseOrderActor buyer, UUID orderId, UpdatePurchaseFinancingRequest request);

    PurchaseOrderResponse accept(PurchaseOrderActor seller, UUID orderId, String notes);

    PurchaseOrderResponse reject(PurchaseOrderActor seller, UUID orderId, String reason);

    PurchaseOrderResponse cancel(PurchaseOrderActor buyer, UUID orderId, String reason);

    /** What the buyer would get back by cancelling now, without cancelling. */
    CancellationOutcome cancellationPreview(PurchaseOrderActor buyer, UUID orderId);

    /** The seller pulls out of an accepted sale; everything the buyer paid is refunded. */
    PurchaseOrderResponse withdraw(PurchaseOrderActor seller, UUID orderId, String reason);

    /** Where the buyer wants a refund sent. */
    PurchaseOrderResponse setRefundAccount(PurchaseOrderActor buyer, UUID orderId, String account);

    /** Buyer or seller asks an admin to review a completed sale. */
    PurchaseOrderResponse openDispute(PurchaseOrderActor actor, UUID orderId, String reason);

    PurchaseOrderResponse resolveDispute(UUID orderId, String resolution);

    PurchaseOrderResponse acceptPartialApproval(PurchaseOrderActor buyer, UUID orderId);

    PurchaseOrderResponse convertToCash(PurchaseOrderActor buyer, UUID orderId);

    PurchaseOrderResponse complete(
            PurchaseOrderActor seller, UUID orderId, String paymentReference);

    /** Moves stale PENDING_SELLER_REVIEW orders to EXPIRED. Returns how many were expired. */
    int expireStaleOrders();

    /** Mirrors a loan application's new status onto the order that opened it. */
    void applyLoanApplicationStatus(
            UUID loanApplicationId, LoanApplication.LoanApplicationStatus loanStatus);
}
