package com.housingplatform.purchase.service;

import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import java.util.List;

/**
 * Keeps the ledger in step with a property order's money: the reservation deposit, the balance and
 * fee payments, their refunds, the bank-financed share and the sale's completion, each linked to
 * the property and its building.
 */
public interface PurchaseLedgerBook {

    /**
     * Records every fact about this order's money that is true now and not yet in the ledger. Safe
     * to call after any change and as often as wanted: each fact is recorded once.
     */
    void sync(PropertyPurchaseOrder order);

    /** The facts {@link #sync} would record, in the order they happened. */
    List<LedgerPosting> facts(PropertyPurchaseOrder order);
}
