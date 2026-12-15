package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The bank-financed part of a price: the bank pays the seller directly, so it counts as collected
 * by the seller and as money held for the sale until the sale settles.
 */
@Component
public class FinancedByBankType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.FINANCED_BY_BANK;
    }

    @Override
    public String shortCode() {
        return "FB";
    }

    @Override
    public String title() {
        return "Paid by the bank to the seller";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.RECEIPT;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(
                        AccountCode.COLLECTED_BY_SELLER,
                        p.payee(),
                        p.amount(),
                        "Paid by the bank to the seller"),
                LedgerLine.credit(
                        AccountCode.CUSTOMER_FUNDS_HELD, p.payer(), p.amount(), "Bank financing"));
    }
}
