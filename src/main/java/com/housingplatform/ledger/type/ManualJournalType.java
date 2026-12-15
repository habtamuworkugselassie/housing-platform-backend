package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/** An entry finance wrote by hand. The lines are theirs; the ledger still insists they balance. */
@Component
public class ManualJournalType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.MANUAL_JOURNAL;
    }

    @Override
    public String shortCode() {
        return "MJ";
    }

    @Override
    public String title() {
        return "Entry by finance";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.MANUAL;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return p.manualLines() == null ? List.of() : p.manualLines();
    }
}
