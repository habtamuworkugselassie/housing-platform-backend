package com.housingplatform.purchase.service;

import com.housingplatform.property.domain.Property;
import com.housingplatform.purchase.dto.EligibleOffer;
import com.housingplatform.purchase.dto.FinancingChoice;
import com.housingplatform.purchase.dto.FinancingResolution;
import com.housingplatform.purchase.dto.FinancingTerms;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

/**
 * Looks up the property's product catalog and decides whether, and on which terms, a purchase order
 * is bank financed. Shared by the preview and the create paths so the two can never drift.
 *
 * <p>It never does credit scoring: that is the bank's job through the loan application. It only
 * guarantees that an order carries a currently active product with internally consistent numbers.
 */
public interface PropertyFinancingResolver {

    enum NotAppliedReason {
        NONE_AVAILABLE,
        BUYER_DECLINED
    }

    /** Every eligible offer for the property, best (recommended) first. */
    List<EligibleOffer> listEligible(Property property, Currency currency, BigDecimal price);

    /**
     * Decides the financing leg of a new order.
     *
     * @param useFinancing null = automatic, false = cash even if financing exists, true = required
     */
    FinancingResolution resolve(
            Property property,
            Currency currency,
            BigDecimal price,
            Boolean useFinancing,
            FinancingChoice choice);

    /**
     * Re-computes terms for an offer the order already carries (used when the buyer changes the
     * split).
     */
    FinancingTerms recompute(
            Property property,
            Currency currency,
            BigDecimal price,
            UUID financingOfferId,
            FinancingChoice choice);

    FinancingTerms computeTerms(EligibleOffer e, BigDecimal price, FinancingChoice choice);

    /** Standard amortised instalment: P·i / (1 − (1+i)^−n); a zero rate degenerates to P / n. */
    static BigDecimal monthlyInstallment(
            BigDecimal principal, BigDecimal annualRatePercent, int months) {
        if (months <= 0) {
            return null;
        }
        if (annualRatePercent == null || annualRatePercent.signum() == 0) {
            return principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        }
        MathContext mc = new MathContext(20, RoundingMode.HALF_EVEN);
        BigDecimal i =
                annualRatePercent
                        .divide(BigDecimal.valueOf(100), mc)
                        .divide(BigDecimal.valueOf(12), mc);
        BigDecimal factor = BigDecimal.ONE.add(i).pow(months, mc);
        BigDecimal denominator = BigDecimal.ONE.subtract(BigDecimal.ONE.divide(factor, mc));
        return principal.multiply(i, mc).divide(denominator, 2, RoundingMode.HALF_UP);
    }
}
