package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** A paid service fee is owed back: income and its VAT down, a refund owed up. */
@Component
public class FeeRefundOwedType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.FEE_REFUND_OWED;
    }

    @Override
    public String shortCode() {
        return "FO";
    }

    @Override
    public String title() {
        return "Service fee owed back";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.REFUND;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(
                                AccountCode.SERVICE_FEE_INCOME,
                                null,
                                p.amount().subtract(p.tax()),
                                "Service fee returned")
                        .as(EntryPurpose.SERVICE_FEE),
                LedgerLine.debit(AccountCode.VAT_PAYABLE, null, p.tax(), "VAT on the fee returned")
                        .as(EntryPurpose.VAT),
                LedgerLine.credit(
                        AccountCode.REFUNDS_PAYABLE, p.payer(), p.amount(), "Refund owed"));
    }
}
