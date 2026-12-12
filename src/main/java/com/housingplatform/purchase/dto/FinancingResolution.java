package com.housingplatform.purchase.dto;

import com.housingplatform.purchase.service.PropertyFinancingResolver.NotAppliedReason;

/** Outcome of {@link #resolve}: either terms to embed, or the reason the order stays cash. */
public record FinancingResolution(FinancingTerms terms, NotAppliedReason notAppliedReason) {
    public boolean applied() {
        return terms != null;
    }

    public static FinancingResolution notApplied(NotAppliedReason reason) {
        return new FinancingResolution(null, reason);
    }
}
