package com.housingplatform.ledger.domain;

/** The chart of accounts. A code is never renumbered or reused once money has been posted to it. */
public enum AccountCode {
    /** Money a payment provider collected and has not yet settled to the bank. One per provider. */
    GATEWAY_CLEARING(1010, AccountCategory.ASSET, "Payment provider clearing"),
    /** Money received by transfer into the platform's own bank account. */
    PLATFORM_BANK(1020, AccountCategory.ASSET, "Platform bank account"),
    /** Money a buyer paid straight to the seller, recorded here so the sale adds up. */
    COLLECTED_BY_SELLER(1030, AccountCategory.ASSET, "Collected directly by the seller"),

    /** Deposits and payments held for a sale that is not yet completed. One per buyer. */
    CUSTOMER_FUNDS_HELD(2010, AccountCategory.LIABILITY, "Customer funds held"),
    /** Refunds owed and not yet sent. One per buyer. */
    REFUNDS_PAYABLE(2020, AccountCategory.LIABILITY, "Refunds payable"),
    /** Proceeds of completed sales owed to the seller. One per seller. */
    SELLER_PAYABLE(2030, AccountCategory.LIABILITY, "Payable to sellers"),
    VAT_PAYABLE(2040, AccountCategory.LIABILITY, "VAT payable"),
    /** The share kept when a buyer cancels late, until it is decided who keeps it. */
    CANCELLATION_RETAINED(2050, AccountCategory.LIABILITY, "Retained on cancellation"),

    SERVICE_FEE_INCOME(4010, AccountCategory.INCOME, "Service fee income"),
    SPONSORSHIP_INCOME(4020, AccountCategory.INCOME, "Sponsorship and booth income"),
    /** A retained cancellation share, once it is decided that the platform keeps it. */
    CANCELLATION_INCOME(4030, AccountCategory.INCOME, "Cancellation income"),

    /** What a payment provider keeps from a payout. */
    PROVIDER_CHARGES(5010, AccountCategory.EXPENSE, "Payment provider charges"),
    /** Finance's own corrections, when no other account fits. */
    ADJUSTMENTS(5090, AccountCategory.EXPENSE, "Adjustments"),

    /** The value of things promised or given up without money moving. */
    COMMITMENTS(9010, AccountCategory.MEMO, "Commitments and waivers (memo)"),
    /** The other side of {@link #COMMITMENTS}; the two always cancel out. */
    COMMITMENTS_CONTRA(9020, AccountCategory.MEMO, false, "Commitments and waivers, contra (memo)");

    private final int number;
    private final AccountCategory category;
    private final boolean normalDebit;
    private final String title;

    AccountCode(int number, AccountCategory category, String title) {
        this(number, category, category.isNormalDebit(), title);
    }

    AccountCode(int number, AccountCategory category, boolean normalDebit, String title) {
        this.number = number;
        this.category = category;
        this.normalDebit = normalDebit;
        this.title = title;
    }

    public int number() {
        return number;
    }

    public AccountCategory category() {
        return category;
    }

    public String title() {
        return title;
    }

    public boolean isNormalDebit() {
        return normalDebit;
    }
}
