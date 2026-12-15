package com.housingplatform.ledger.domain;

/** The transaction types, grouped the way finance thinks about them. */
public enum TypeFamily {
    RECEIPT("Money received"),
    REFUND("Refunds"),
    SALE_OUTCOME("Sale completed"),
    PROVIDER_AND_BANK("Provider and bank"),
    PAYING_OUT("Money paid out"),
    MEMO("Commitments and waivers"),
    MANUAL("Entered by finance");

    private final String title;

    TypeFamily(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
