package com.housingplatform.payment.dto;

import java.math.BigDecimal;

/**
 * What a provider says about a payment, in the same terms for every provider.
 *
 * @param status {@link #SUCCESS}, {@link #PENDING} or {@link #FAILED}
 * @param reference the provider's own reference for the payment
 * @param txRef our reference, as sent at checkout
 * @param method how it was paid, as the provider names it
 * @param charge what the provider charged for the transaction, when it says
 */
public record PaymentVerification(
        String status,
        BigDecimal amount,
        String currency,
        String reference,
        String txRef,
        String method,
        String type,
        BigDecimal charge) {

    public static final String SUCCESS = "success";
    public static final String PENDING = "pending";
    public static final String FAILED = "failed";

    public boolean isSuccess() {
        return SUCCESS.equalsIgnoreCase(status);
    }

    public boolean isFailed() {
        return FAILED.equalsIgnoreCase(status);
    }
}
