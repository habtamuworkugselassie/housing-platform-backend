package com.housingplatform.purchase.service;

import com.housingplatform.purchase.dto.OnlineLimits;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;

/**
 * The most one online (Chapa) payment may be, per currency. Chapa refuses larger amounts at
 * checkout ("amount is greater than the maximum amount supported by the currency"; ETB 75,000 on
 * the test account). Admins set it (site_settings); null means no limit is enforced here.
 */
public interface OnlinePaymentLimits {

    OnlineLimits get();

    /** Null for no limit. */
    BigDecimal maxFor(Currency currency);

    /** A zero or empty value removes the limit for that currency. */
    OnlineLimits set(BigDecimal maxEtb, BigDecimal maxUsd);
}
