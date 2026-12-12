package com.housingplatform.payment.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * A company that moves the money for an online payment. Each provider has one {@code
 * PaymentProviderHandler}; adding a bank, telebirr or M-Pesa directly means adding a value here and
 * a handler bean, and nothing in the order, deposit or reservation code changes.
 */
public enum PaymentProvider {
    /** Chapa hosted checkout: cards plus the wallets Chapa aggregates. */
    CHAPA;

    /** How the provider appears in a webhook address: {@code /api/v1/payments/{slug}/webhook}. */
    public String slug() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static Optional<PaymentProvider> fromSlug(String slug) {
        if (slug == null) {
            return Optional.empty();
        }
        for (PaymentProvider p : values()) {
            if (p.slug().equalsIgnoreCase(slug.trim())) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }
}
