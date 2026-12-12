package com.housingplatform.payment.domain;

/** What became of a payment notification a provider sent us. */
public enum NotificationOutcome {
    /** Authentic and understood; the payment it names was re-checked with the provider. */
    ACCEPTED,
    /** Not signed by the provider. */
    REJECTED,
    /** Authentic, but it names no payment of ours. */
    MALFORMED,
    /** Sent to the address of a provider this platform does not use. */
    UNKNOWN_PROVIDER
}
