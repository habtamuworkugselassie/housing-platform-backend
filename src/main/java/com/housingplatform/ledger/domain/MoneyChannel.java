package com.housingplatform.ledger.domain;

/** Where money physically went, which decides the cash account of a transaction. */
public enum MoneyChannel {
    /** Through a payment provider (Chapa today; telebirr, M-Pesa and banks later). */
    GATEWAY(AccountCode.GATEWAY_CLEARING),
    /** By transfer into the platform's bank account. */
    BANK_TRANSFER(AccountCode.PLATFORM_BANK),
    /** Straight to the seller, outside the platform. */
    DIRECT_TO_SELLER(AccountCode.COLLECTED_BY_SELLER);

    private final AccountCode cashAccount;

    MoneyChannel(AccountCode cashAccount) {
        this.cashAccount = cashAccount;
    }

    public AccountCode cashAccount() {
        return cashAccount;
    }
}
