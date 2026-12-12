package com.housingplatform.payment.service.impl;

import com.housingplatform.payment.domain.NotificationOutcome;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.payment.service.PaymentGateway;
import com.housingplatform.payment.service.PaymentNotificationService;
import com.housingplatform.payment.service.PaymentProviderHandler;
import com.housingplatform.payment.service.PaymentReferenceOwner;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** See {@link PaymentNotificationService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentNotificationServiceImpl implements PaymentNotificationService {

    private final PaymentGateway gateway;
    private final List<PaymentReferenceOwner> owners;

    @Override
    public NotificationOutcome receive(
            String providerSlug, Map<String, String> headers, String payload) {
        Optional<PaymentProvider> provider = PaymentProvider.fromSlug(providerSlug);
        if (provider.isEmpty()) {
            return NotificationOutcome.UNKNOWN_PROVIDER;
        }
        PaymentProviderHandler handler = gateway.handler(provider.get());
        if (!handler.isAuthentic(headers, payload)) {
            log.warn("Rejected a {} notification with a bad or missing signature", provider.get());
            return NotificationOutcome.REJECTED;
        }
        Optional<String> reference = handler.referenceOf(payload);
        if (reference.isEmpty()) {
            return NotificationOutcome.MALFORMED;
        }
        String txRef = reference.get();
        try {
            owners.stream()
                    .filter(o -> o.ownsTxRef(txRef))
                    .findFirst()
                    .ifPresentOrElse(
                            o -> o.handleProviderNotification(txRef),
                            () -> log.warn("No payment found for reference {}", txRef));
        } catch (RuntimeException e) {
            // The notification is only a prompt: the payment is also re-checked when the buyer
            // returns and by the scheduled sweep, so a failure here is logged, not retried.
            log.warn("Notification for {} could not be processed: {}", txRef, e.getMessage());
        }
        return NotificationOutcome.ACCEPTED;
    }
}
