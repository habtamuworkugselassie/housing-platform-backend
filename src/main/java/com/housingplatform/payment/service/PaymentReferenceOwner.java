package com.housingplatform.payment.service;

/**
 * Something that takes online payments (deposits, balance payments, marketplace orders, booth
 * reservations). When a provider reports on a payment, the owner of its reference is asked to
 * re-check it.
 */
public interface PaymentReferenceOwner {

    /** Whether the reference belongs to a payment of this kind. */
    boolean ownsTxRef(String txRef);

    /** Re-checks the payment with its provider and applies the result. */
    void handleProviderNotification(String txRef);
}
