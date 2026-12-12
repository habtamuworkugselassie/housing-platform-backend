package com.housingplatform.purchase.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Buyer input that influences the split. All fields optional. */
public record FinancingChoice(
        UUID financingOfferId,
        BigDecimal financedAmount,
        BigDecimal downPaymentAmount,
        Integer requestedTenureMonths) {
    public static FinancingChoice none() {
        return new FinancingChoice(null, null, null, null);
    }
}
