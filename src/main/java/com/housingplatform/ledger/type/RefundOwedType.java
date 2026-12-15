package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A sale is cancelled: the money held for it becomes a refund owed, less any share that is kept.
 */
@Component
public class RefundOwedType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.REFUND_OWED;
    }

    @Override
    public String shortCode() {
        return "RO";
    }

    @Override
    public String title() {
        return "Refund owed on a cancelled sale";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.REFUND;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(
                        AccountCode.CUSTOMER_FUNDS_HELD, p.payer(), p.amount(), "Sale cancelled"),
                LedgerLine.credit(
                        AccountCode.REFUNDS_PAYABLE,
                        p.payer(),
                        p.amount().subtract(p.retained()),
                        "Refund owed"),
                LedgerLine.credit(
                                AccountCode.CANCELLATION_RETAINED,
                                null,
                                p.retained(),
                                "Kept under the cancellation terms")
                        .as(EntryPurpose.CANCELLATION_RETAINED));
    }
}
