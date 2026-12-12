package com.housingplatform.payment.chapa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.payment.dto.ChapaInitializeRequest;
import com.housingplatform.payment.dto.ChapaVerifyResult;
import com.housingplatform.payment.dto.CheckoutRequest;
import com.housingplatform.payment.dto.PaymentVerification;
import com.housingplatform.payment.service.PaymentProviderHandler;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Chapa as a payment provider: hosted checkout for cards and the wallets Chapa aggregates. */
@Component
@RequiredArgsConstructor
public class ChapaPaymentHandler implements PaymentProviderHandler {

    /**
     * What Chapa accepts in {@code preferred_payment_methods} (verified against its API; unknown
     * names are rejected). Chapa has no code for cards, so a card sends no preference and the
     * checkout shows every enabled method.
     */
    private static final Map<PaymentChannel, String> CHAPA_CODES =
            Map.of(
                    PaymentChannel.TELEBIRR, "telebirr",
                    PaymentChannel.CBE_BIRR, "cbebirr",
                    PaymentChannel.MPESA, "mpesa",
                    PaymentChannel.AWASH_BIRR, "awashbirr");

    private final ChapaClient client;
    private final ChapaProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public PaymentProvider supports() {
        return PaymentProvider.CHAPA;
    }

    @Override
    public boolean isConfigured() {
        return client.isConfigured();
    }

    /** Wallets hold birr only; a payment in another currency goes by card. */
    @Override
    public Set<PaymentChannel> channels(String currency) {
        return "ETB".equalsIgnoreCase(currency)
                ? EnumSet.allOf(PaymentChannel.class)
                : EnumSet.of(PaymentChannel.CARD);
    }

    @Override
    public String initialize(CheckoutRequest r, String notificationUrl) {
        String code = r.channel() == null ? null : CHAPA_CODES.get(r.channel());
        return client.initialize(
                        new ChapaInitializeRequest(
                                r.amount(),
                                r.currency(),
                                r.reference(),
                                r.email(),
                                r.firstName(),
                                r.lastName(),
                                r.phoneNumber(),
                                notificationUrl,
                                r.returnUrl(),
                                r.title(),
                                r.description(),
                                code == null ? List.of() : List.of(code)))
                .checkoutUrl();
    }

    @Override
    public PaymentVerification verify(String reference) {
        ChapaVerifyResult v = client.verify(reference);
        if (v == null) {
            return null;
        }
        return new PaymentVerification(
                v.status(),
                v.amount(),
                v.currency(),
                v.reference(),
                v.txRef(),
                v.method(),
                v.type(),
                v.charge());
    }

    @Override
    public boolean isAuthentic(Map<String, String> headers, String payload) {
        return ChapaSignature.matches(
                properties.getWebhookSecret(),
                payload,
                headers.get("chapa-signature"),
                headers.get("x-chapa-signature"));
    }

    /** chapa.co sends {@code tx_ref}; chapa.global (v2) calls it {@code merchant_reference}. */
    @Override
    public Optional<String> referenceOf(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            for (JsonNode candidate :
                    List.of(
                            node.path("tx_ref"),
                            node.path("data").path("tx_ref"),
                            node.path("merchant_reference"))) {
                String ref = candidate.asText(null);
                if (ref != null && !ref.isBlank()) {
                    return Optional.of(ref);
                }
            }
            return Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
