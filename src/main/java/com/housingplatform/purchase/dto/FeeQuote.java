package com.housingplatform.purchase.dto;

import java.math.BigDecimal;

/** What an order on {@code price} would owe; all zero when no markup and no VAT apply. */
public record FeeQuote(
        BigDecimal markupPercent,
        BigDecimal markupAmount,
        BigDecimal vatRate,
        BigDecimal vatAmount,
        BigDecimal total) {
    public boolean isEmpty() {
        return total.signum() == 0;
    }
}
