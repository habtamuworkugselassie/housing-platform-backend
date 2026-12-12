package com.housingplatform.purchase.service;

import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.purchase.dto.CancellationTerms;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * Works out what goes back to the buyer when a sale is cancelled. One rule for every kind of sale:
 *
 * <ul>
 *   <li>the seller cancels, or the order never got as far as acceptance: everything is refunded;
 *   <li>the buyer cancels within the cooling-off period after acceptance: everything is refunded;
 *   <li>the buyer cancels after that: the configured percentage is refunded and the rest is kept.
 * </ul>
 */
public final class SaleCancellationPolicy {

    private SaleCancellationPolicy() {}

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public static CancellationOutcome full(BigDecimal paid, CancellationOutcome.Basis basis) {
        BigDecimal p = money(paid);
        return new CancellationOutcome(p, p, BigDecimal.ZERO.setScale(2), HUNDRED, basis, null);
    }

    /**
     * @param paid what the buyer has paid; zero or null when nothing was paid
     * @param acceptedAt when the seller accepted; null when it has not
     * @param terms the terms the order was placed under
     */
    public static CancellationOutcome buyerCancels(
            BigDecimal paid, LocalDateTime acceptedAt, LocalDateTime now, CancellationTerms terms) {
        BigDecimal p = money(paid);
        if (p.signum() == 0) {
            return full(p, CancellationOutcome.Basis.NOTHING_PAID);
        }
        if (acceptedAt == null) {
            return full(p, CancellationOutcome.Basis.BEFORE_ACCEPTANCE);
        }
        LocalDateTime windowEnds =
                terms.coolingOffDays() > 0 ? acceptedAt.plusDays(terms.coolingOffDays()) : null;
        if (windowEnds != null && !now.isAfter(windowEnds)) {
            return new CancellationOutcome(
                    p,
                    p,
                    BigDecimal.ZERO.setScale(2),
                    HUNDRED,
                    CancellationOutcome.Basis.COOLING_OFF,
                    windowEnds);
        }
        BigDecimal percent = terms.buyerRefundPercent().min(HUNDRED).max(BigDecimal.ZERO);
        BigDecimal refund = p.multiply(percent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return new CancellationOutcome(
                p,
                refund,
                p.subtract(refund),
                percent,
                CancellationOutcome.Basis.AFTER_COOLING_OFF,
                windowEnds);
    }

    private static BigDecimal money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }
}
