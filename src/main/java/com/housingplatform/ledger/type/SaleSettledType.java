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
 * A sale is completed: the money held for it is now the seller's, less the platform's fee. What the
 * seller already collected directly is taken off what the platform owes them.
 */
@Component
public class SaleSettledType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.SALE_SETTLED;
    }

    @Override
    public String shortCode() {
        return "SS";
    }

    @Override
    public String title() {
        return "Sale completed";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.SALE_OUTCOME;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(
                        AccountCode.CUSTOMER_FUNDS_HELD, p.payer(), p.amount(), "Sale completed"),
                LedgerLine.credit(
                        AccountCode.SELLER_PAYABLE,
                        p.payee(),
                        p.amount().subtract(p.fee()),
                        "Sale proceeds"),
                LedgerLine.credit(
                                AccountCode.SERVICE_FEE_INCOME,
                                null,
                                p.fee().subtract(p.tax()),
                                "Service fee")
                        .as(EntryPurpose.SERVICE_FEE),
                LedgerLine.credit(AccountCode.VAT_PAYABLE, null, p.tax(), "VAT on the fee")
                        .as(EntryPurpose.VAT),
                LedgerLine.debit(
                        AccountCode.SELLER_PAYABLE,
                        p.payee(),
                        p.direct(),
                        "Already collected by the seller"),
                LedgerLine.credit(
                        AccountCode.COLLECTED_BY_SELLER,
                        p.payee(),
                        p.direct(),
                        "Settled against the sale"));
    }
}
