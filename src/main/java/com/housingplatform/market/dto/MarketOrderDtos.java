package com.housingplatform.market.dto;

import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.Quote;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.dto.MarketDtos.SellerSummary;
import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.purchase.dto.PurchaseBalanceResponse.BankAccount;
import com.housingplatform.shared.domain.TransferRecipient;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

/** Quote requests, quotes and product orders. */
public final class MarketOrderDtos {
    private MarketOrderDtos() {}

    // ------------------------------------------------------------------ quotes

    @Data
    public static class QuoteRequestCreate {
        @NotNull private UUID listingId;

        @DecimalMin(value = "0.01", message = "Quantity must be positive")
        private BigDecimal quantity;

        private String unit;
        private String message;
        private String deliveryRegion;
        private LocalDate neededBy;
    }

    @Data
    public static class QuoteCreate {
        @NotNull
        @DecimalMin(value = "0.01", message = "Unit price must be positive")
        private BigDecimal unitPrice;

        @NotNull
        @DecimalMin(value = "0.01", message = "Quantity must be positive")
        private BigDecimal quantity;

        private Boolean vatInclusive;
        private Integer leadTimeDays;
        private LocalDate validUntil;
        private String notes;
    }

    @Data
    public static class ReasonRequest {
        private String reason;
    }

    @Data
    @Builder
    public static class BuyerSummary {
        private UUID userId;
        private String name;
        private String email;
        private String phone;
        private UUID organizationId;
        private String organizationName;
    }

    @Data
    @Builder
    public static class ListingRef {
        private UUID id;
        private String slug;
        private String title;
        private String unit;
        private String imageUrl;
        private BigDecimal unitPrice;
        private String currency;
        private boolean vatInclusive;
    }

    @Data
    @Builder
    public static class QuoteResponse {
        private UUID id;
        private UUID requestId;
        private BigDecimal unitPrice;
        private BigDecimal quantity;
        private BigDecimal total;
        private String currency;
        private boolean vatInclusive;
        private Integer leadTimeDays;
        private LocalDate validUntil;
        private String notes;
        private Quote.Status status;
        private boolean expired;
        private UUID orderId;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    public static class QuoteRequestResponse {
        private UUID id;
        private ListingRef listing;
        private SellerSummary seller;
        private BuyerSummary buyer;
        private BigDecimal quantity;
        private String unit;
        private String message;
        private String deliveryRegion;
        private LocalDate neededBy;
        private QuoteRequest.Status status;
        private String declineReason;
        private LocalDateTime expiresAt;
        private List<QuoteResponse> quotes;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    // ------------------------------------------------------------------ orders

    @Data
    public static class ProductOrderCreate {
        /** Either a listing with a quantity, or an accepted quote. */
        private UUID listingId;

        private UUID quoteId;

        @DecimalMin(value = "0.01", message = "Quantity must be positive")
        private BigDecimal quantity;

        @NotNull private ProductOrder.PaymentMethod paymentMethod;
        private PaymentChannel preferredMethod;
        private String deliveryAddress;
        private String deliveryRegion;
        private String contactPhone;
        private String contactEmail;
        private String notes;
    }

    /** Order the listed bill-of-quantities lines from their suppliers, one order per supplier. */
    @Data
    public static class BoqOrderRequest {
        @NotNull private UUID boqId;
        @jakarta.validation.constraints.NotEmpty private java.util.List<BoqOrderLine> lines;
        @NotNull private ProductOrder.PaymentMethod paymentMethod;

        /** Defaults to the project's site address when blank. */
        private String deliveryAddress;

        private String deliveryRegion;
        private String contactPhone;
        private String contactEmail;
        private String notes;
    }

    @Data
    public static class BoqOrderLine {
        @NotNull private UUID boqItemId;

        @NotNull
        @DecimalMin(value = "0.01", message = "Quantity must be positive")
        private BigDecimal quantity;
    }

    @Data
    @Builder
    public static class BoqOrderResponse {
        private java.util.List<ProductOrderResponse> orders;
        private BigDecimal total;
    }

    @Data
    public static class NoteRequest {
        private String note;
    }

    @Data
    public static class ConfirmPaymentRequest {
        private String reference;

        /** An admin's correction of whose account a bank transfer actually arrived in. */
        private TransferRecipient paidTo;
    }

    /** What a project has received from, or is waiting for from, its suppliers for one product. */
    @Data
    @Builder
    public static class ProjectStockRow {
        private UUID projectId;
        private String projectName;
        private UUID listingId;
        private String title;
        private String unit;
        private BigDecimal received;
        private BigDecimal onTheWay;
        private BigDecimal receivedValue;
        private String currency;
    }

    @Data
    @Builder
    public static class OrderItemResponse {
        private UUID id;
        private UUID listingId;
        private UUID boqItemId;
        private String listingSlug;
        private String title;
        private String unit;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
        private boolean vatInclusive;
        private BigDecimal lineTotal;
        private String imageUrl;
    }

    @Data
    @Builder
    public static class OrderHistoryResponse {
        private ProductOrder.Status status;
        private String note;
        private UUID actorUserId;
        private LocalDateTime at;
    }

    @Data
    @Builder
    public static class ProductOrderResponse {
        private UUID id;
        private String orderNumber;
        private SellerSummary seller;
        private BuyerSummary buyer;
        private UUID quoteId;

        /** Construction project and bill of quantities the order was placed for, if any. */
        private UUID projectId;

        private String projectName;
        private UUID boqId;
        private ProductOrder.Status status;
        private ProductOrder.PaymentMethod paymentMethod;
        private ProductOrder.PaymentStatus paymentStatus;
        private String currency;
        private BigDecimal subtotal;
        private BigDecimal vatAmount;
        private BigDecimal feeMarkupPercent;
        private BigDecimal feeMarkupAmount;
        private BigDecimal feeVatRate;
        private BigDecimal feeVatAmount;
        private BigDecimal feeTotal;
        private BigDecimal total;
        private String deliveryAddress;
        private String deliveryRegion;
        private String contactPhone;
        private String contactEmail;
        private String notes;
        private String sellerNote;
        private String rejectReason;
        private String cancelReason;
        private String checkoutUrl;
        private boolean checkoutAvailable;
        private BigDecimal onlineMaxPerPayment;
        private List<PaymentChannel> onlineMethods;
        private BankAccount bankAccount;

        /** The seller's own account, for a transfer sent straight to them. */
        private BankAccount sellerBankAccount;

        /** For a bank transfer already reported: whose account it was sent to. */
        private TransferRecipient paidTo;

        private String transferReference;
        private String paymentReference;
        private LocalDateTime paidAt;
        private boolean hasSlip;
        private String slipFileName;
        private LocalDateTime acceptedAt;
        private LocalDateTime dispatchedAt;
        private LocalDateTime deliveredAt;
        private LocalDateTime completedAt;

        /** Who cancelled the order: BUYER, SELLER or ADMIN. */
        private ProductOrder.Party cancelledBy;

        /** The cancellation terms the order was placed under. */
        private BigDecimal cancelRefundPercent;

        private Integer coolingOffDays;
        private ProductOrder.RefundStatus refundStatus;
        private BigDecimal refundAmount;
        private BigDecimal retainedAmount;
        private String refundReference;
        private LocalDateTime refundedAt;
        private String refundAccount;

        /** The seller's return policy as it applies to this order. */
        private boolean returnPermitted;

        private Integer returnWindowDays;
        private LocalDateTime returnWindowEndsAt;
        private ProductOrder.ReturnStatus returnStatus;
        private String returnReason;
        private LocalDateTime returnRequestedAt;
        private String returnDecisionNote;
        private LocalDateTime returnDecidedAt;
        private LocalDateTime returnReceivedAt;
        private ProductOrder.DisputeStatus disputeStatus;
        private String disputeReason;
        private ProductOrder.Party disputeOpenedBy;
        private LocalDateTime disputeOpenedAt;
        private String disputeResolution;
        private LocalDateTime disputeResolvedAt;
        private List<OrderItemResponse> items;
        private List<OrderHistoryResponse> history;

        /** What the caller may do now. */
        private List<String> actions;

        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    public static class CheckoutResponse {
        private UUID orderId;
        private String checkoutUrl;
        private ProductOrder.PaymentStatus paymentStatus;
    }

    @Data
    @Builder
    public static class SellerOrderStats {
        private long placed;
        private long accepted;
        private long paid;
        private long dispatched;
        private long openQuotes;
    }
}
