package com.housingplatform.ledger.type;

import com.housingplatform.ledger.dto.LedgerTypes;
import org.springframework.stereotype.Component;

/** Memo: A reservation deposit that was due was waived by an admin. */
@Component
public class DepositWaivedType extends MemoType {

    @Override
    public String name() {
        return LedgerTypes.DEPOSIT_WAIVED;
    }

    @Override
    public String shortCode() {
        return "MW";
    }

    @Override
    public String title() {
        return "Deposit waived";
    }
}
