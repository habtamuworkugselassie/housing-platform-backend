package com.housingplatform.purchase.domain;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.shared.domain.BaseAuditEntity;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.domain.TransferRecipient;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * Money paid towards an order's balance: an online Chapa checkout, a bank transfer the buyer
 * reports with a slip, or a payment the seller/admin records. Only PAID ones count.
 */
@Entity
@Table(name = "purchase_balance_payments")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class PurchaseBalancePayment extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PropertyPurchaseOrder purchaseOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Channel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Status status;

    /** What the money is for: the balance of the price, or the service fee (markup + VAT). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private Purpose purpose = Purpose.BALANCE;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    /** Online: our reference at Chapa, unique per checkout. */
    @Column(name = "tx_ref", unique = true, length = 64)
    private String txRef;

    @Column(name = "checkout_url", length = 1024)
    private String checkoutUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_method", length = 24)
    private PaymentChannel preferredMethod;

    /** The provider that carries this payment; it is verified with the same one. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_provider", nullable = false, length = 30)
    @Builder.Default
    private PaymentProvider paymentProvider = PaymentProvider.CHAPA;

    @Column(name = "provider_reference")
    private String providerReference;

    /** As reported by Chapa, e.g. "telebirr". */
    @Column(name = "payment_method", length = 64)
    private String paymentMethod;

    /** Bank transfer or recorded payment: the bank's transaction reference. */
    @Column(name = "reference")
    private String reference;

    @Column(name = "paid_on")
    private LocalDate paidOn;

    /** Private storage URL of the transfer slip; never handed to clients. */
    @Column(name = "slip_url", columnDefinition = "TEXT")
    private String slipUrl;

    @Column(name = "slip_file_name")
    private String slipFileName;

    @Column(name = "slip_content_type", length = 100)
    private String slipContentType;

    @Column(name = "submitted_by_user_id")
    private UUID submittedByUserId;

    @Column(name = "reviewed_by_user_id")
    private UUID reviewedByUserId;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    /** Failure or rejection reason, or a reviewer's note. */
    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    /** For a bank transfer: whose account the buyer sent it to. Null is the seller. */
    @Enumerated(EnumType.STRING)
    @Column(name = "paid_to", length = 16)
    private TransferRecipient paidTo;

    /** Whether the money went to the seller without passing through the platform. */
    public boolean collectedBySeller() {
        return channel == Channel.RECORDED
                || (channel == Channel.BANK_TRANSFER
                        && TransferRecipient.orDefault(paidTo) == TransferRecipient.SELLER);
    }

    public enum Purpose {
        BALANCE,
        FEES
    }

    public enum Channel {
        ONLINE,
        BANK_TRANSFER,
        /** Entered by the seller or an admin for money received outside the platform. */
        RECORDED
    }

    public enum Status {
        /** Online checkout started, waiting for Chapa. */
        PENDING,
        /** Bank transfer reported, waiting for the seller or an admin to confirm. */
        SUBMITTED,
        PAID,
        FAILED,
        REJECTED,
        CANCELLED,
        /** Paid, then the order closed: money must go back. */
        REFUND_PENDING,
        REFUNDED
    }
}
