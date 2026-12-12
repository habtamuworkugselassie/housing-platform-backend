package com.housingplatform.purchase.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * What goes back to the buyer when a sale is cancelled, and why.
 *
 * @param paid what the buyer paid and is subject to the rule
 * @param refundAmount what goes back
 * @param retainedAmount what is kept
 * @param refundPercent the percentage that applied (100 for a full refund)
 * @param coolingOffEndsAt when the full-refund period ends or ended; null when there is none
 */
public record CancellationOutcome(
        BigDecimal paid,
        BigDecimal refundAmount,
        BigDecimal retainedAmount,
        BigDecimal refundPercent,
        Basis basis,
        LocalDateTime coolingOffEndsAt) {

    /** Why the refund is what it is; shown to the buyer before they confirm. */
    public enum Basis {
        NOTHING_PAID,
        BEFORE_ACCEPTANCE,
        COOLING_OFF,
        AFTER_COOLING_OFF,
        SELLER_CANCELLED
    }

    public boolean full() {
        return retainedAmount.signum() == 0;
    }
}
