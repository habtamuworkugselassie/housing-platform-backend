package com.housingplatform.ledger.domain;

/**
 * What money is for. A transaction has the purpose of the sale it belongs to; each of its items has
 * its own, so the fee and the tax inside a payment are told apart from the payment itself. The
 * transaction's type says what happened (received, refund owed, refund sent); the purpose says what
 * for.
 */
public enum EntryPurpose {
    /** The reservation deposit that holds a property for the buyer. */
    PROPERTY_RESERVATION("Property reservation"),
    /** The rest of a property's price. */
    PROPERTY_PURCHASE("Property purchase"),
    /** A marketplace order for products or services. */
    MARKET_ORDER("Marketplace order"),
    /** A sponsorship package or an exhibition booth. */
    SPONSORSHIP("Sponsorship payment"),
    /** The platform's service fee, without its tax. */
    SERVICE_FEE("Service fee"),
    /** Value added tax collected for the tax authority. */
    VAT("VAT"),
    /** The share of a payment kept when a buyer cancels late. */
    CANCELLATION_RETAINED("Retained on cancellation"),
    /** The value of a tender's award; a commitment, not a payment. */
    TENDER("Tender"),
    /** A bank loan for a purchase. */
    LOAN("Bank loan"),
    /** Money a payment provider paid out to the platform's bank. */
    SETTLEMENT("Provider settlement"),
    /** What the provider kept from a payout. */
    PROVIDER_CHARGES("Provider charges"),
    /** Money paid out to a seller. */
    PAYOUT("Payout to seller"),
    /** A correction entered by finance. */
    ADJUSTMENT("Adjustment");

    private final String title;

    EntryPurpose(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
