package com.housingplatform.ledger.type;

import com.housingplatform.ledger.dto.LedgerTypes;
import org.springframework.stereotype.Component;

/** Memo: A sponsorship package was given without payment; recorded at the package price. */
@Component
public class SponsorshipComplimentaryType extends MemoType {

    @Override
    public String name() {
        return LedgerTypes.SPONSORSHIP_COMPLIMENTARY;
    }

    @Override
    public String shortCode() {
        return "MC";
    }

    @Override
    public String title() {
        return "Complimentary sponsorship";
    }
}
