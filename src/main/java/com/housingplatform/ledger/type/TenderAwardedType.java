package com.housingplatform.ledger.type;

import com.housingplatform.ledger.dto.LedgerTypes;
import org.springframework.stereotype.Component;

/** Memo: A tender was awarded at this value. The contract is paid outside the platform. */
@Component
public class TenderAwardedType extends MemoType {

    @Override
    public String name() {
        return LedgerTypes.TENDER_AWARDED;
    }

    @Override
    public String shortCode() {
        return "MT";
    }

    @Override
    public String title() {
        return "Tender awarded";
    }
}
