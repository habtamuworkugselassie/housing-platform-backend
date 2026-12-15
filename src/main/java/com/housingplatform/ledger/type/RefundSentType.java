package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** A refund owed is sent to the buyer: what is owed down, cash down. */
@Component
public class RefundSentType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.REFUND_SENT;
    }

    @Override
    public String shortCode() {
        return "RS";
    }

    @Override
    public String title() {
        return "Refund sent";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.REFUND;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(AccountCode.REFUNDS_PAYABLE, p.payer(), p.amount(), "Refund sent"),
                CashLines.out(p, p.amount()));
    }
}
