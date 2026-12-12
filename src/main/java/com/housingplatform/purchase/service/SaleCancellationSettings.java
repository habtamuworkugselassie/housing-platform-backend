package com.housingplatform.purchase.service;

import com.housingplatform.purchase.dto.CancellationTerms;
import java.math.BigDecimal;

/**
 * What a buyer gets back when the buyer is the one who cancels a sale, for every kind of sale on
 * the platform (properties, products, services). A super admin sets it; an order keeps the terms in
 * force when it was placed, so a later change never alters a deal already made.
 *
 * <ul>
 *   <li>{@code buyerRefundPercent}: the share of what the buyer paid that is returned once the
 *       seller has accepted and the cooling-off period is over. 100 returns everything.
 *   <li>{@code coolingOffDays}: days after the seller's acceptance during which the buyer may still
 *       cancel for a full refund. 0 means no such period.
 * </ul>
 *
 * A seller who cancels, a declined loan and an order the seller never accepted always refund in
 * full; those cases do not come here.
 */
public interface SaleCancellationSettings {

    /** Matches the deposit terms buyers signed before this was configurable: 10% may be kept. */
    BigDecimal DEFAULT_REFUND_PERCENT = new BigDecimal("90");

    int DEFAULT_COOLING_OFF_DAYS = 3;

    /**
     * Orders placed before the terms were recorded on the order: the signed 10% rule, no window.
     */
    CancellationTerms LEGACY = new CancellationTerms(DEFAULT_REFUND_PERCENT, 0);

    /** The terms in force now; an order placed now is placed under them. */
    CancellationTerms get();

    /** Sets both terms; rejects a percentage outside 0-100 and a period outside 0-60 days. */
    CancellationTerms set(BigDecimal buyerRefundPercent, Integer coolingOffDays);
}
