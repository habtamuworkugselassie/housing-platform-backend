package com.housingplatform.payment.service;

import com.housingplatform.payment.domain.NotificationOutcome;
import java.util.Map;

/** Receives what providers tell us about payments and passes it to whoever owns the payment. */
public interface PaymentNotificationService {

    /**
     * @param providerSlug the provider named in the address the notification was posted to
     * @param headers request headers, names in lower case
     */
    NotificationOutcome receive(String providerSlug, Map<String, String> headers, String payload);
}
