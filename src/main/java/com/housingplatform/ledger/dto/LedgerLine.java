package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import java.math.BigDecimal;

/**
 * One item a transaction type asks for, before it has an account row.
 *
 * @param owner whose account; {@link LedgerParty#PLATFORM} for the platform's own
 * @param purpose what this item is for; null takes the transaction's purpose
 */
public record LedgerLine(
        AccountCode code,
        LedgerParty owner,
        BigDecimal debit,
        BigDecimal credit,
        String note,
        EntryPurpose purpose) {

    public static LedgerLine debit(
            AccountCode code, LedgerParty owner, BigDecimal amount, String note) {
        return new LedgerLine(code, party(owner), amount, BigDecimal.ZERO, note, null);
    }

    public static LedgerLine credit(
            AccountCode code, LedgerParty owner, BigDecimal amount, String note) {
        return new LedgerLine(code, party(owner), BigDecimal.ZERO, amount, note, null);
    }

    private static LedgerParty party(LedgerParty owner) {
        return owner == null ? LedgerParty.PLATFORM : owner;
    }

    /** The same item, for a purpose of its own: the fee or the tax inside a payment. */
    public LedgerLine as(EntryPurpose own) {
        return new LedgerLine(code, owner, debit, credit, note, own);
    }

    public boolean isZero() {
        return debit.signum() == 0 && credit.signum() == 0;
    }
}
