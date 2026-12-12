package com.housingplatform.payment.service;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.payment.dto.CheckoutRequest;
import com.housingplatform.payment.dto.CheckoutSession;
import com.housingplatform.payment.dto.PaymentVerification;
import java.util.List;

/**
 * The single door to online payments. Orders, deposits and reservations ask this for a checkout and
 * for the state of a payment; which provider answers is decided here, per channel.
 */
public interface PaymentGateway {

    /** True when at least one provider can take a payment. */
    boolean isConfigured();

    /** The channels a buyer can pay through in the given currency, in display order. */
    List<PaymentChannel> channels(String currency);

    /** Opens a checkout with the provider that carries the request's channel. */
    CheckoutSession initialize(CheckoutRequest request);

    /**
     * The state of a payment, asked of the provider that carried it.
     *
     * @param provider the provider recorded when the checkout was opened; null means the default,
     *     for payments made before the provider was recorded
     */
    PaymentVerification verify(PaymentProvider provider, String reference);

    /** Public URL of this API, used for return links when the web address is not configured. */
    String publicApiBaseUrl();

    /** The handler of a provider. */
    PaymentProviderHandler handler(PaymentProvider provider);
}
