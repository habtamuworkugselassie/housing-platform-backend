package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import java.math.BigDecimal;

/** The cash side of a transaction: which account the money physically went into or out of. */
final class CashLines {

    private CashLines() {}

    static LedgerLine in(LedgerPosting p, BigDecimal amount) {
        return LedgerLine.debit(code(p), owner(p), amount, "Received");
    }

    static LedgerLine out(LedgerPosting p, BigDecimal amount) {
        return LedgerLine.credit(code(p), owner(p), amount, "Sent");
    }

    private static MoneyChannel channel(LedgerPosting p) {
        return p.channel() == null ? MoneyChannel.BANK_TRANSFER : p.channel();
    }

    private static AccountCode code(LedgerPosting p) {
        return channel(p).cashAccount();
    }

    /** A provider has its own clearing account; money the seller collected is the seller's. */
    private static LedgerParty owner(LedgerPosting p) {
        return switch (channel(p)) {
            case GATEWAY -> LedgerParty.provider(p.provider());
            case DIRECT_TO_SELLER -> p.payee() == null ? LedgerParty.PLATFORM : p.payee();
            case BANK_TRANSFER -> LedgerParty.PLATFORM;
        };
    }
}
