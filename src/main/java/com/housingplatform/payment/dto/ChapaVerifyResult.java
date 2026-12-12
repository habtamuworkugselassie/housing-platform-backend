package com.housingplatform.payment.dto;

import java.math.BigDecimal;

/** What Chapa says about a transaction; {@code status} is "success", "pending" or "failed". */
public record ChapaVerifyResult(
        String status,
        BigDecimal amount,
        String currency,
        String reference,
        String txRef,
        String method,
        String type,
        BigDecimal charge) {
    public boolean isSuccess() {
        return "success".equalsIgnoreCase(status);
    }

    public boolean isFailed() {
        return "failed".equalsIgnoreCase(status);
    }
}
