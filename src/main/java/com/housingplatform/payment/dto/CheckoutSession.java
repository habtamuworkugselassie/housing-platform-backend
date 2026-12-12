package com.housingplatform.payment.dto;

import com.housingplatform.payment.domain.PaymentProvider;

/**
 * A checkout a provider opened for a payment.
 *
 * @param provider who carries the payment; kept with the payment so it is verified with the same
 *     provider later
 * @param checkoutUrl where to send the buyer to pay
 */
public record CheckoutSession(PaymentProvider provider, String checkoutUrl) {}
