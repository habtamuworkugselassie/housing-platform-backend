package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import java.util.List;

/**
 * A fact with a value and no money moving: a waiver, an award, an approval. It is written to the
 * two memorandum accounts, which always cancel out and are kept apart from the real books.
 */
abstract class MemoType implements LedgerTransactionType {

    @Override
    public TypeFamily family() {
        return TypeFamily.MEMO;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(AccountCode.COMMITMENTS, null, p.amount(), title()),
                LedgerLine.credit(AccountCode.COMMITMENTS_CONTRA, null, p.amount(), title()));
    }
}
