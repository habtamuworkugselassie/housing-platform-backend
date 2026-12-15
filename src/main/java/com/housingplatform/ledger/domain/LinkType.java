package com.housingplatform.ledger.domain;

/**
 * What an operation's money concerns. A new kind of record the platform sells or contracts is a new
 * value here and nothing else: no column, no table.
 */
public enum LinkType {
    PROPERTY("Property"),
    BUILDING("Building"),
    MARKET_LISTING("Marketplace listing"),
    TENDER("Tender"),
    TENDER_BID("Tender bid"),
    QUOTE("Quote"),
    PROJECT("Construction project"),
    BOQ("Bill of quantities"),
    SPONSORSHIP_PACKAGE("Sponsorship package"),
    BOOTH("Booth"),
    LOAN_APPLICATION("Loan application"),
    AGENT("Agent");

    private final String title;

    LinkType(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
