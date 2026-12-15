package com.housingplatform.ledger.dto;

/** The names of the transaction types, for the modules that report money. */
public final class LedgerTypes {

    /** A buyer's money arrived and is held for a sale that is not yet completed. */
    public static final String FUNDS_RECEIVED = "FUNDS_RECEIVED";

    /** The platform's service fee was paid; it is income, with its VAT set aside. */
    public static final String FEE_RECEIVED = "FEE_RECEIVED";

    /** A sponsorship package or booth was paid for. */
    public static final String SPONSORSHIP_RECEIVED = "SPONSORSHIP_RECEIVED";

    /** A sale was cancelled: held money becomes a refund owed, less any share that is kept. */
    public static final String REFUND_OWED = "REFUND_OWED";

    /** A refund on a sale already completed: it comes out of what the seller is owed. */
    public static final String REFUND_OWED_BY_SELLER = "REFUND_OWED_BY_SELLER";

    /** A paid service fee is owed back. */
    public static final String FEE_REFUND_OWED = "FEE_REFUND_OWED";

    /** A refund owed was sent to the buyer. */
    public static final String REFUND_SENT = "REFUND_SENT";

    /** A sale was completed: the money held for it is now the seller's. */
    public static final String SALE_SETTLED = "SALE_SETTLED";

    /** The bank-financed part of a price, paid by the bank straight to the seller. */
    public static final String FINANCED_BY_BANK = "FINANCED_BY_BANK";

    /** A payment provider paid collected money into the platform's bank, less its charges. */
    public static final String PROVIDER_SETTLEMENT = "PROVIDER_SETTLEMENT";

    /** Sale proceeds were paid out to a seller. */
    public static final String SELLER_PAYOUT = "SELLER_PAYOUT";

    /** VAT set aside was paid to the tax authority. */
    public static final String VAT_REMITTED = "VAT_REMITTED";

    /** A retained cancellation share was given to the platform (income) or to the seller. */
    public static final String RETAINED_RELEASED = "RETAINED_RELEASED";

    /** Memo: a deposit that was due was waived. No money moved. */
    public static final String DEPOSIT_WAIVED = "DEPOSIT_WAIVED";

    /** Memo: a sponsorship package was given without payment. No money moved. */
    public static final String SPONSORSHIP_COMPLIMENTARY = "SPONSORSHIP_COMPLIMENTARY";

    /** Memo: a tender was awarded at this value. No money moved through the platform. */
    public static final String TENDER_AWARDED = "TENDER_AWARDED";

    /** Memo: a bank approved a loan of this amount. No money moved through the platform. */
    public static final String LOAN_APPROVED = "LOAN_APPROVED";

    /** An entry finance wrote by hand, line by line. */
    public static final String MANUAL_JOURNAL = "MANUAL_JOURNAL";

    private LedgerTypes() {}
}
