package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** A buyer's money arrives and is held for the sale: cash up, what is owed to the buyer up. */
@Component
public class FundsReceivedType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.FUNDS_RECEIVED;
    }

    @Override
    public String shortCode() {
        return "FR";
    }

    @Override
    public String title() {
        return "Payment received and held";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.RECEIPT;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                CashLines.in(p, p.amount()),
                LedgerLine.credit(
                        AccountCode.CUSTOMER_FUNDS_HELD,
                        p.payer(),
                        p.amount(),
                        "Held for the sale"));
    }
}
