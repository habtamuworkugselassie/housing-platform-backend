package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** Sale proceeds are paid out to a seller: the platform owes them less and its bank holds less. */
@Component
public class SellerPayoutType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.SELLER_PAYOUT;
    }

    @Override
    public String shortCode() {
        return "SO";
    }

    @Override
    public String title() {
        return "Paid out to a seller";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.PAYING_OUT;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(AccountCode.SELLER_PAYABLE, p.payee(), p.amount(), "Paid out"),
                LedgerLine.credit(AccountCode.PLATFORM_BANK, null, p.amount(), "Sent"));
    }
}
