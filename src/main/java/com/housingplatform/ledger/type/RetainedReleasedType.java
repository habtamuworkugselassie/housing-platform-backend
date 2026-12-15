package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A share kept on a late cancellation is given to whoever it belongs to: to the seller when one is
 * named, otherwise it becomes the platform's income.
 */
@Component
public class RetainedReleasedType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.RETAINED_RELEASED;
    }

    @Override
    public String shortCode() {
        return "RR";
    }

    @Override
    public String title() {
        return "Retained share released";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.PAYING_OUT;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        LedgerLine to =
                p.payee() == null
                        ? LedgerLine.credit(
                                AccountCode.CANCELLATION_INCOME,
                                null,
                                p.amount(),
                                "Kept by the platform")
                        : LedgerLine.credit(
                                AccountCode.SELLER_PAYABLE,
                                p.payee(),
                                p.amount(),
                                "Passed to the seller");
        return List.of(
                LedgerLine.debit(AccountCode.CANCELLATION_RETAINED, null, p.amount(), "Released"),
                to);
    }
}
