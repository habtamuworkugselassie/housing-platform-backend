package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** A sponsorship package or booth is paid for: cash up, income up, any VAT set aside. */
@Component
public class SponsorshipReceivedType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.SPONSORSHIP_RECEIVED;
    }

    @Override
    public String shortCode() {
        return "SP";
    }

    @Override
    public String title() {
        return "Sponsorship payment received";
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
                        AccountCode.SPONSORSHIP_INCOME,
                        null,
                        p.amount().subtract(p.tax()),
                        "Sponsorship"),
                LedgerLine.credit(AccountCode.VAT_PAYABLE, null, p.tax(), "VAT")
                        .as(EntryPurpose.VAT));
    }
}
