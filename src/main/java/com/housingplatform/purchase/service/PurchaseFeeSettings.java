package com.housingplatform.purchase.service;

import com.housingplatform.purchase.dto.FeeQuote;
import com.housingplatform.purchase.dto.FeeRates;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The provider's markup and the VAT charged on top of the price, set by admins (site_settings).
 * Buyers pay markup = price x markup %, and VAT = (price + markup) x VAT %, as one service-fee
 * payment once the seller accepts. The amounts are fixed on each order when it is placed.
 */
public interface PurchaseFeeSettings {

    FeeRates rates();

    FeeRates set(BigDecimal markupPercent, BigDecimal vatRate);

    FeeQuote quote(BigDecimal price);

    /** No markup means no fee at all: VAT is only collected together with the provider's markup. */
    static FeeQuote quote(BigDecimal price, FeeRates rates) {
        BigDecimal pct = rates.markupPercent() == null ? BigDecimal.ZERO : rates.markupPercent();
        BigDecimal rate = rates.vatRate() == null ? BigDecimal.ZERO : rates.vatRate();
        if (price == null || pct.signum() <= 0) {
            return new FeeQuote(
                    pct,
                    BigDecimal.ZERO.setScale(2),
                    rate,
                    BigDecimal.ZERO.setScale(2),
                    BigDecimal.ZERO.setScale(2));
        }
        BigDecimal markup =
                price.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal vat =
                price.add(markup)
                        .multiply(rate)
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new FeeQuote(pct, markup, rate, vat, markup.add(vat));
    }
}
