package com.housingplatform.construction.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Planned against spent for a project, revised by its approved change orders. Spent is what the
 * phases record as their actual cost; committed is the material ordered and not cancelled.
 */
public record ProjectBudgetSummary(
        String currency,
        BigDecimal originalBudget,
        BigDecimal approvedChanges,
        BigDecimal pendingChanges,
        BigDecimal revisedBudget,
        BigDecimal spent,
        BigDecimal committed,
        BigDecimal remaining,
        boolean overBudget,
        LocalDate plannedEndDate,
        int approvedDays,
        LocalDate revisedEndDate,
        List<PhaseBudget> phases) {

    public record PhaseBudget(
            UUID phaseId,
            String name,
            BigDecimal budget,
            BigDecimal approvedChanges,
            BigDecimal revisedBudget,
            BigDecimal actualCost,
            BigDecimal variance,
            boolean overBudget) {}
}
