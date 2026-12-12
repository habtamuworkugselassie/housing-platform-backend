package com.housingplatform.purchase.dto;

import java.math.BigDecimal;

/**
 * What a buyer gets back on cancelling a sale after the seller accepted it.
 *
 * @param buyerRefundPercent the share of what the buyer paid that is refunded, 0 to 100
 * @param coolingOffDays days after acceptance in which the buyer still gets everything back
 */
public record CancellationTerms(BigDecimal buyerRefundPercent, int coolingOffDays) {}
