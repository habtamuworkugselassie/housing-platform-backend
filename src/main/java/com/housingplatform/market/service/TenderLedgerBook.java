package com.housingplatform.market.service;

import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.market.domain.Tender;
import java.util.List;

/**
 * Tenders move no money through the platform today. An award still has a value, which the ledger
 * keeps as a memo entry linked to the tender and the winning bid; the day a tender payment exists
 * it is recorded under the same operation.
 */
public interface TenderLedgerBook {

    /** Records the award once the tender is awarded. Safe to call again. */
    void sync(Tender tender);

    List<LedgerPosting> facts(Tender tender);
}
