package com.housingplatform.purchase.dto;

import com.housingplatform.purchase.domain.PurchaseOrderFinancing.FinancingMode;
import java.math.BigDecimal;

/** The concrete split and schedule for one eligible offer. */
public record FinancingTerms(
        EligibleOffer eligible,
        FinancingMode mode,
        BigDecimal financedAmount,
        BigDecimal cashPortion,
        BigDecimal coverageRatio,
        int tenureMonths,
        BigDecimal estimatedMonthlyInstallment) {}
