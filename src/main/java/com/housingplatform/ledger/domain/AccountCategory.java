package com.housingplatform.ledger.domain;

/** The five kinds of account; the first two rows of a balance sheet and an income statement. */
public enum AccountCategory {
    ASSET(true),
    EXPENSE(true),
    LIABILITY(false),
    EQUITY(false),
    INCOME(false),
    /**
     * Off the balance sheet: commitments and waivers that have a value but move no money. Kept
     * apart from the real accounts in every report.
     */
    MEMO(true);

    private final boolean normalDebit;

    AccountCategory(boolean normalDebit) {
        this.normalDebit = normalDebit;
    }

    /** True when a debit increases the account (assets, expenses); false when a credit does. */
    public boolean isNormalDebit() {
        return normalDebit;
    }

    /** True for accounts that never hold money. */
    public boolean isMemo() {
        return this == MEMO;
    }
}
