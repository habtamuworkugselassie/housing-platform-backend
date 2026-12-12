package com.housingplatform.payment.dto;

import com.housingplatform.payment.domain.PaymentChannel;
import java.math.BigDecimal;

/**
 * A payment to collect online, in terms every provider understands.
 *
 * @param reference our own reference for the payment; the provider echoes it back
 * @param returnUrl where the buyer lands after paying
 * @param channel how the buyer chose to pay; null lets the provider offer everything it has
 */
public record CheckoutRequest(
        BigDecimal amount,
        String currency,
        String reference,
        String email,
        String firstName,
        String lastName,
        String phoneNumber,
        String returnUrl,
        String title,
        String description,
        PaymentChannel channel) {}
