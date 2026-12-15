package com.housingplatform.market.domain;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.shared.domain.BaseAuditEntity;
import com.housingplatform.shared.domain.TransferRecipient;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A purchase order for marketplace products. One seller per order; the buyer pays the goods plus
 * the platform's service fee online (Chapa), by bank transfer (slip, confirmed by the seller or an
 * admin) or on delivery.
 */
@Entity
@Table(name = "product_orders")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class ProductOrder extends BaseAuditEntity {

    public enum Status {
        /** Placed by the buyer, waiting for the seller. */
        PLACED,
        /** Seller accepted; payment (if any up front) is now due. */
        ACCEPTED,
        /** Paid (online or confirmed transfer); seller prepares the goods. */
        PAID,
        DISPATCHED,
        /** Buyer confirmed receipt. */
        DELIVERED,
        COMPLETED,
        REJECTED,
        CANCELLED
    }

    public enum PaymentMethod {
        ONLINE,
        BANK_TRANSFER,
        ON_DELIVERY
    }

    public enum PaymentStatus {
        NONE,
        PENDING,
        /** Bank transfer slip uploaded, waiting for confirmation. */
        SUBMITTED,
        PAID,
        FAILED
    }

    /** Statuses in which the order is still moving. */
    public static final Set<Status> OPEN =
            EnumSet.of(
                    Status.PLACED,
                    Status.ACCEPTED,
                    Status.PAID,
                    Status.DISPATCHED,
                    Status.DELIVERED);

    @Column(name = "order_number", nullable = false, unique = true, length = 40)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_org_id")
    private Organization seller;

    @Column(name = "buyer_user_id", nullable = false)
    private UUID buyerUserId;

    @Column(name = "buyer_org_id")
    private UUID buyerOrgId;

    @Column(name = "quote_id")
    private UUID quoteId;

    /** Construction project the order is for, when placed from its bill of quantities. */
    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "boq_id")
    private UUID boqId;

    /** Set once the delivered items have been added to the project's inventory. */
    @Column(name = "site_stocked_at")
    private LocalDateTime siteStockedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.PLACED;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20)
    @Builder.Default
    private PaymentMethod paymentMethod = PaymentMethod.ONLINE;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 20)
    @Builder.Default
    private PaymentStatus paymentStatus = PaymentStatus.NONE;

    @Column(nullable = false, length = 10)
    @Builder.Default
    private String currency = "ETB";

    /** Goods, VAT inclusive. */
    @Column(nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal subtotal = BigDecimal.ZERO;

    /** VAT added to lines priced without VAT (already inside {@link #subtotal}). */
    @Column(name = "vat_amount", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal vatAmount = BigDecimal.ZERO;

    @Column(name = "fee_markup_percent", precision = 7, scale = 3)
    private BigDecimal feeMarkupPercent;

    @Column(name = "fee_markup_amount", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal feeMarkupAmount = BigDecimal.ZERO;

    @Column(name = "fee_vat_rate", precision = 7, scale = 3)
    private BigDecimal feeVatRate;

    @Column(name = "fee_vat_amount", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal feeVatAmount = BigDecimal.ZERO;

    /** Subtotal plus platform fee: what the buyer pays. */
    @Column(nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal total = BigDecimal.ZERO;

    @Column(name = "delivery_address", length = 500)
    private String deliveryAddress;

    @Column(name = "delivery_region")
    private String deliveryRegion;

    @Column(name = "contact_phone", length = 40)
    private String contactPhone;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "seller_note", columnDefinition = "TEXT")
    private String sellerNote;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "tx_ref", length = 40)
    private String txRef;

    /** The provider that carries this payment; it is verified with the same one. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_provider", nullable = false, length = 30)
    @Builder.Default
    private PaymentProvider paymentProvider = PaymentProvider.CHAPA;

    @Column(name = "checkout_url", length = 1000)
    private String checkoutUrl;

    @Column(name = "payment_attempts", nullable = false)
    @Builder.Default
    private int paymentAttempts = 0;

    @Column(name = "payment_reference")
    private String paymentReference;

    /** For a bank transfer: whose account the buyer sent it to. Null is the seller. */
    @Enumerated(EnumType.STRING)
    @Column(name = "paid_to", length = 16)
    private TransferRecipient paidTo;

    /** Whether the buyer's money went to the seller without passing through the platform. */
    public boolean collectedBySeller() {
        return paymentMethod == PaymentMethod.ON_DELIVERY
                || (paymentMethod == PaymentMethod.BANK_TRANSFER
                        && TransferRecipient.orDefault(paidTo) == TransferRecipient.SELLER);
    }

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "slip_url", length = 500)
    private String slipUrl;

    @Column(name = "slip_file_name")
    private String slipFileName;

    @Column(name = "slip_content_type", length = 100)
    private String slipContentType;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @Column(name = "dispatched_at")
    private LocalDateTime dispatchedAt;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    // ------------------------------------------------------------ cancellation, return, refund

    /** Who cancelled; decides what is refunded. */
    @Enumerated(EnumType.STRING)
    @Column(name = "cancelled_by", length = 16)
    private Party cancelledBy;

    /** The cancellation terms in force when the order was placed. */
    @Column(name = "cancel_refund_percent", precision = 5, scale = 2)
    private BigDecimal cancelRefundPercent;

    @Column(name = "cooling_off_days")
    private Integer coolingOffDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_status", nullable = false, length = 16)
    @Builder.Default
    private RefundStatus refundStatus = RefundStatus.NONE;

    /** What is owed back to the buyer after a cancellation, a return or a dispute. */
    @Column(name = "refund_amount", precision = 19, scale = 2)
    private BigDecimal refundAmount;

    /** What is kept when the buyer cancels under terms that do not refund everything. */
    @Column(name = "retained_amount", precision = 19, scale = 2)
    private BigDecimal retainedAmount;

    @Column(name = "refund_reference")
    private String refundReference;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    /** Where the buyer wants the refund sent. */
    @Column(name = "refund_account", length = 500)
    private String refundAccount;

    @Enumerated(EnumType.STRING)
    @Column(name = "return_status", length = 16)
    private ReturnStatus returnStatus;

    @Column(name = "return_reason", columnDefinition = "TEXT")
    private String returnReason;

    @Column(name = "return_requested_at")
    private LocalDateTime returnRequestedAt;

    @Column(name = "return_decision_note", columnDefinition = "TEXT")
    private String returnDecisionNote;

    @Column(name = "return_decided_at")
    private LocalDateTime returnDecidedAt;

    @Column(name = "return_received_at")
    private LocalDateTime returnReceivedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "dispute_status", length = 16)
    private DisputeStatus disputeStatus;

    @Column(name = "dispute_reason", columnDefinition = "TEXT")
    private String disputeReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "dispute_opened_by", length = 16)
    private Party disputeOpenedBy;

    @Column(name = "dispute_opened_at")
    private LocalDateTime disputeOpenedAt;

    @Column(name = "dispute_resolution", columnDefinition = "TEXT")
    private String disputeResolution;

    @Column(name = "dispute_resolved_at")
    private LocalDateTime disputeResolvedAt;

    public enum Party {
        BUYER,
        SELLER,
        ADMIN
    }

    public enum RefundStatus {
        NONE,
        /** Money is owed back to the buyer. */
        PENDING,
        REFUNDED
    }

    /** A buyer sending delivered goods back under the seller's return policy. */
    public enum ReturnStatus {
        REQUESTED,
        APPROVED,
        DECLINED,
        /** The seller has the goods back; the refund is owed. */
        RECEIVED
    }

    public enum DisputeStatus {
        OPEN,
        RESOLVED
    }

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<ProductOrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    @Builder.Default
    private List<ProductOrderHistory> history = new ArrayList<>();

    public boolean isOpen() {
        return OPEN.contains(status);
    }

    public BigDecimal feeTotal() {
        return feeMarkupAmount.add(feeVatAmount);
    }
}
