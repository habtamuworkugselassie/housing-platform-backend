package com.housingplatform.purchase.dto;

import com.housingplatform.banking.domain.CreditProduct;
import com.housingplatform.banking.domain.FinancingOffer;
import com.housingplatform.purchase.domain.PurchaseOrderFinancing.OfferLevel;
import java.math.BigDecimal;

/** An ACTIVE offer whose ACTIVE product can actually lend against this price. */
public record EligibleOffer(
        FinancingOffer offer,
        CreditProduct product,
        OfferLevel level,
        BigDecimal interestRate,
        BigDecimal ltvRatio,
        BigDecimal minFinanceable,
        BigDecimal maxFinanceable) {

    public BigDecimal minimumDownPayment(BigDecimal listedPrice) {
        return listedPrice.subtract(maxFinanceable);
    }

    public boolean partialFinancingAllowed() {
        return maxFinanceable.compareTo(minFinanceable) > 0;
    }
}
