package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** The platform's service fee is paid: cash up, income up, and the VAT inside it set aside. */
@Component
public class FeeReceivedType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.FEE_RECEIVED;
    }

    @Override
    public String shortCode() {
        return "FE";
    }

    @Override
    public String title() {
        return "Service fee received";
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
                                AccountCode.SERVICE_FEE_INCOME,
                                null,
                                p.amount().subtract(p.tax()),
                                "Service fee")
                        .as(EntryPurpose.SERVICE_FEE),
                LedgerLine.credit(AccountCode.VAT_PAYABLE, null, p.tax(), "VAT on the fee")
                        .as(EntryPurpose.VAT));
    }
}
