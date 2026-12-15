package com.housingplatform.shared.domain;

/**
 * Whose bank account a buyer's transfer was sent to. The buyer says which when they report the
 * transfer; when they do not, it is taken to have gone to the seller.
 */
public enum TransferRecipient {
    /** Straight to the seller, who confirms it. The platform never holds this money. */
    SELLER,
    /** To the platform's account, to be paid out to the seller. Confirmed by the platform. */
    PLATFORM;

    /** What a missing value means. */
    public static TransferRecipient orDefault(TransferRecipient given) {
        return given == null ? SELLER : given;
    }
}
