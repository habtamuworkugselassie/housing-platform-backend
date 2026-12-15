package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** VAT that was set aside is paid to the tax authority. */
@Component
public class VatRemittedType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.VAT_REMITTED;
    }

    @Override
    public String shortCode() {
        return "VR";
    }

    @Override
    public String title() {
        return "VAT paid to the tax authority";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.PAYING_OUT;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(AccountCode.VAT_PAYABLE, null, p.amount(), "Paid over"),
                LedgerLine.credit(AccountCode.PLATFORM_BANK, null, p.amount(), "Sent"));
    }
}
