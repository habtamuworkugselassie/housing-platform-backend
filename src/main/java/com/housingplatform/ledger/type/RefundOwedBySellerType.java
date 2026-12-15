package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A refund on a sale that was already completed (a return or a settled dispute): it comes out of
 * what the seller is owed.
 */
@Component
public class RefundOwedBySellerType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.REFUND_OWED_BY_SELLER;
    }

    @Override
    public String shortCode() {
        return "RB";
    }

    @Override
    public String title() {
        return "Refund owed on a completed sale";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.REFUND;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(
                        AccountCode.SELLER_PAYABLE, p.payee(), p.amount(), "Refund to the buyer"),
                LedgerLine.credit(
                        AccountCode.REFUNDS_PAYABLE, p.payer(), p.amount(), "Refund owed"));
    }
}
