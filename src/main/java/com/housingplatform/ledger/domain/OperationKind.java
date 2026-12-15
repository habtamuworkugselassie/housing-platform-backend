package com.housingplatform.ledger.domain;

/** The kind of sale or deal a group of transactions belongs to. */
public enum OperationKind {
    PROPERTY_SALE("Property sale"),
    MARKET_ORDER("Marketplace order"),
    SPONSORSHIP("Sponsorship"),
    TENDER("Tender"),
    LOAN("Bank loan"),
    /** Entered by finance and not tied to one sale: a provider payout, a tax payment. */
    FINANCE_ENTRY("Finance entry");

    private final String title;

    OperationKind(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
