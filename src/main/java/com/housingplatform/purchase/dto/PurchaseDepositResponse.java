package com.housingplatform.purchase.dto;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.purchase.domain.PurchaseDeposit;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PurchaseDepositResponse {
    private BigDecimal amount;
    private Currency currency;
    private PurchaseDeposit.DepositStatus status;
    private LocalDateTime dueAt;
    private String provider;
    private String txRef;

    /** Present while a checkout is pending so the client can resume it. */
    private String checkoutUrl;

    private String providerReference;
    private String paymentMethod;

    /** Set when an ETB deposit is paid in another currency: the ETB amount and the rate used. */
    private BigDecimal baseAmount;

    private Currency baseCurrency;
    private BigDecimal exchangeRate;

    /** The method the buyer picked on our side, if any. */
    private PaymentChannel preferredMethod;

    private LocalDateTime paidAt;
    private String failureReason;
    private Integer attempts;

    /** True when the buyer still has to sign the deposit terms before paying. */
    private Boolean termsPending;

    /** True when card checkout is available on this server. */
    private Boolean checkoutAvailable;

    private String refundReference;

    /** After a cancellation: what is owed back to the buyer and what is kept. */
    private BigDecimal refundAmount;

    private BigDecimal retainedAmount;
    private LocalDateTime refundedAt;
    private String waiveReason;
}
