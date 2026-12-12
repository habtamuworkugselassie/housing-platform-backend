package com.housingplatform.purchase.service;

import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.dto.CancellationTerms;

/** The cancellation terms a property order was placed under. */
public final class PurchaseOrderTerms {

    private PurchaseOrderTerms() {}

    /**
     * Orders from before the terms were recorded keep the rule in the deposit terms they signed.
     */
    public static CancellationTerms of(PropertyPurchaseOrder order) {
        if (order.getCancelRefundPercent() == null) {
            return SaleCancellationSettings.LEGACY;
        }
        return new CancellationTerms(
                order.getCancelRefundPercent(),
                order.getCoolingOffDays() == null ? 0 : order.getCoolingOffDays());
    }
}
