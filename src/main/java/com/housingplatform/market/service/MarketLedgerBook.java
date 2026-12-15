package com.housingplatform.market.service;

import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.market.domain.ProductOrder;
import java.util.List;

/**
 * Keeps the ledger in step with a marketplace order's money: the payment, a refund on cancellation,
 * return or dispute, and the sale's completion, each linked to the listings on the order and to its
 * quote, project and bill of quantities.
 */
public interface MarketLedgerBook {

    /**
     * Records every fact about this order's money that is true now and not yet in the ledger. Safe
     * to call after any change and as often as wanted: each fact is recorded once.
     */
    void sync(ProductOrder order);

    /** The facts {@link #sync} would record, in the order they happened. */
    List<LedgerPosting> facts(ProductOrder order);
}
