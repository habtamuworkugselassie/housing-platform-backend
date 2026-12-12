package com.housingplatform.payment.service.impl;

import com.housingplatform.payment.config.PaymentsProperties;
import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.payment.dto.CheckoutRequest;
import com.housingplatform.payment.dto.CheckoutSession;
import com.housingplatform.payment.dto.PaymentVerification;
import com.housingplatform.payment.service.PaymentGateway;
import com.housingplatform.payment.service.PaymentProviderHandler;
import com.housingplatform.shared.exception.BusinessException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** See {@link PaymentGateway}. Every {@link PaymentProviderHandler} bean registers itself here. */
@Service
@Slf4j
public class PaymentGatewayImpl implements PaymentGateway {

    /** Payments made before the provider was recorded all went through Chapa. */
    static final PaymentProvider DEFAULT_PROVIDER = PaymentProvider.CHAPA;

    private final Map<PaymentProvider, PaymentProviderHandler> handlers =
            new EnumMap<>(PaymentProvider.class);
    private final PaymentsProperties properties;

    public PaymentGatewayImpl(
            List<PaymentProviderHandler> handlers, PaymentsProperties properties) {
        for (PaymentProviderHandler h : handlers) {
            PaymentProviderHandler clash = this.handlers.put(h.supports(), h);
            if (clash != null) {
                throw new IllegalStateException(
                        "Two payment handlers registered for " + h.supports());
            }
        }
        this.properties = properties;
    }

    @Override
    public boolean isConfigured() {
        return handlers.values().stream().anyMatch(PaymentProviderHandler::isConfigured);
    }

    @Override
    public List<PaymentChannel> channels(String currency) {
        // Before any provider has credentials the list still says what will be offered; whether a
        // checkout can actually be opened is isConfigured().
        boolean anyConfigured = isConfigured();
        List<PaymentChannel> out = new ArrayList<>();
        for (PaymentChannel channel : PaymentChannel.values()) {
            boolean offered =
                    handlers.values().stream()
                            .anyMatch(
                                    h ->
                                            (h.isConfigured() || !anyConfigured)
                                                    && h.channels(currency).contains(channel));
            if (offered) {
                out.add(channel);
            }
        }
        return out;
    }

    @Override
    public CheckoutSession initialize(CheckoutRequest request) {
        PaymentChannel channel =
                request.channel() == null ? PaymentChannel.CARD : request.channel();
        PaymentProviderHandler handler = route(channel, request.currency());
        if (handler == null) {
            throw new BusinessException("Online payment is not available for this method yet");
        }
        String url = handler.initialize(request, notificationUrl(handler.supports()));
        return new CheckoutSession(handler.supports(), url);
    }

    @Override
    public PaymentVerification verify(PaymentProvider provider, String reference) {
        return handler(provider == null ? DEFAULT_PROVIDER : provider).verify(reference);
    }

    @Override
    public String publicApiBaseUrl() {
        return properties.getPublicApiBaseUrl();
    }

    @Override
    public PaymentProviderHandler handler(PaymentProvider provider) {
        PaymentProviderHandler handler = handlers.get(provider);
        if (handler == null) {
            log.error("No payment handler registered for {}", provider);
            throw new BusinessException("This payment provider is not available");
        }
        return handler;
    }

    /** The configured provider for a channel: the routed one, else the first that offers it. */
    private PaymentProviderHandler route(PaymentChannel channel, String currency) {
        PaymentProvider routed = properties.getRouting().get(channel);
        if (routed != null) {
            PaymentProviderHandler h = handlers.get(routed);
            if (offers(h, channel, currency)) {
                return h;
            }
        }
        for (PaymentProviderHandler h : handlers.values()) {
            if (offers(h, channel, currency)) {
                return h;
            }
        }
        return null;
    }

    private static boolean offers(
            PaymentProviderHandler h, PaymentChannel channel, String currency) {
        return h != null && h.isConfigured() && h.channels(currency).contains(channel);
    }

    private String notificationUrl(PaymentProvider provider) {
        String base = properties.getPublicApiBaseUrl();
        if (base == null || base.isBlank()) {
            return null; // the provider then uses the address set in its dashboard
        }
        return base.replaceAll("/$", "") + "/api/v1/payments/" + provider.slug() + "/webhook";
    }
}
