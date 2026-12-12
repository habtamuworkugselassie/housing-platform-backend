package com.housingplatform.payment.service;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.payment.dto.CheckoutRequest;
import com.housingplatform.payment.dto.PaymentVerification;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One payment provider, behind the same four operations. The rest of the platform never talks to a
 * provider directly: it goes through {@link PaymentGateway}, which picks the handler.
 *
 * <p>To add a provider (a bank, telebirr, M-Pesa): add it to {@link PaymentProvider}, write a bean
 * implementing this interface, and route channels to it under {@code payments.routing}.
 */
public interface PaymentProviderHandler {

    /** The provider this handler speaks to. */
    PaymentProvider supports();

    /** False until the provider's credentials are set; an unconfigured provider is never used. */
    boolean isConfigured();

    /** The channels this provider can collect in the given currency. */
    Set<PaymentChannel> channels(String currency);

    /**
     * Opens a checkout and returns where to send the buyer.
     *
     * @param notificationUrl where the provider should post its notification for this payment; null
     *     when this API has no public address configured
     */
    String initialize(CheckoutRequest request, String notificationUrl);

    /** Asks the provider for the state of a payment, by our reference. */
    PaymentVerification verify(String reference);

    /** Whether a notification really came from the provider. Header names are lower-case. */
    boolean isAuthentic(Map<String, String> headers, String payload);

    /** Our reference for the payment a notification is about, if it names one. */
    Optional<String> referenceOf(String payload);
}
