package com.housingplatform.payment.domain;

/**
 * How a buyer chooses to pay online, whichever provider ends up carrying the payment. The same
 * channel can be served by different providers over time (telebirr through Chapa today, telebirr
 * directly later); routing decides which.
 */
public enum PaymentChannel {
    TELEBIRR,
    CBE_BIRR,
    MPESA,
    AWASH_BIRR,
    CARD;

    /** Wallets are paid from a phone number; a card is not. */
    public boolean isWallet() {
        return this != CARD;
    }
}
