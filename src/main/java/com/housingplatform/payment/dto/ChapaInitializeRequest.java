package com.housingplatform.payment.dto;

import java.math.BigDecimal;

public record ChapaInitializeRequest(
        BigDecimal amount,
        String currency,
        String txRef,
        String email,
        String firstName,
        String lastName,
        String phoneNumber,
        String callbackUrl,
        String returnUrl,
        String title,
        String description,
        /** Chapa {@code preferred_payment_methods}; empty shows every enabled method. */
        java.util.List<String> preferredPaymentMethods) {}
