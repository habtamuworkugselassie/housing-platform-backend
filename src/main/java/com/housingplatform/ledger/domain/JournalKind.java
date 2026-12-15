package com.housingplatform.ledger.domain;

/** What finance can enter by hand. Each becomes one transaction once a second person approves. */
public enum JournalKind {
    /** A payment provider paid collected money into the bank. */
    PROVIDER_SETTLEMENT("Provider paid out to the bank"),
    /** Sale proceeds paid out to a seller. */
    SELLER_PAYOUT("Payout to a seller"),
    /** VAT paid to the tax authority. */
    VAT_REMITTED("VAT paid to the tax authority"),
    /** A retained cancellation share given to the platform or to the seller. */
    RETAINED_RELEASED("Release a retained share"),
    /** A sponsorship payment received outside the online checkout. */
    OFFLINE_SPONSORSHIP_PAYMENT("Sponsorship payment received offline"),
    /** Free debit and credit lines. */
    MANUAL_JOURNAL("Manual entry"),
    /** Undo a posted transaction with a mirrored one. */
    REVERSAL("Reverse a transaction");

    private final String title;

    JournalKind(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
