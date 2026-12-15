package com.housingplatform.ledger.type;

import com.housingplatform.ledger.dto.LedgerTypes;
import org.springframework.stereotype.Component;

/** Memo: A bank approved a loan of this amount for a purchase. */
@Component
public class LoanApprovedType extends MemoType {

    @Override
    public String name() {
        return LedgerTypes.LOAN_APPROVED;
    }

    @Override
    public String shortCode() {
        return "ML";
    }

    @Override
    public String title() {
        return "Bank loan approved";
    }
}
