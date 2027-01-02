package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.BillOfQuantities;
import com.housingplatform.construction.domain.BoQItem;
import com.housingplatform.construction.domain.BoqRateComponent;
import com.housingplatform.construction.dto.BoqCostSummary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A bill's figures, worked out in one place so the bill, its summary and the budgets agree. */
final class BoqCosts {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private BoqCosts() {}

    /** The price of one unit from its parts: each part's quantity per unit times its rate. */
    static BigDecimal unitPrice(List<BoqRateComponent> parts) {
        return money(
                parts.stream()
                        .map(p -> p.getQuantityPerUnit().multiply(p.getRate()))
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /** What the lines are multiplied by once overhead, profit and contingency are added. */
    static BigDecimal markup(BillOfQuantities b) {
        return BigDecimal.ONE.add(
                percent(b.getOverheadPercent())
                        .add(percent(b.getProfitPercent()))
                        .add(percent(b.getContingencyPercent()))
                        .divide(HUNDRED));
    }

    static BoqCostSummary summary(BillOfQuantities b, Map<UUID, String> phaseNames) {
        Map<BoQItem.Kind, BigDecimal> byKind = new LinkedHashMap<>();
        Map<String, BigDecimal> bySection = new LinkedHashMap<>();
        Map<UUID, BigDecimal> byPhase = new LinkedHashMap<>();
        Map<String, BigDecimal> byCost = new LinkedHashMap<>();
        BigDecimal lines = BigDecimal.ZERO;
        for (BoQItem i : b.getItems()) {
            BigDecimal total = nz(i.getTotalPrice());
            lines = lines.add(total);
            byKind.merge(kindOf(i), total, BigDecimal::add);
            bySection.merge(blankToNull(i.getSection()), total, BigDecimal::add);
            byPhase.merge(i.getPhaseId(), total, BigDecimal::add);
            if (i.getComponents() == null || i.getComponents().isEmpty()) {
                byCost.merge("NOT_BROKEN_DOWN", total, BigDecimal::add);
            } else {
                for (BoqRateComponent p : i.getComponents()) {
                    byCost.merge(
                            p.getKind().name(),
                            money(
                                    p.getQuantityPerUnit()
                                            .multiply(p.getRate())
                                            .multiply(nz(i.getQuantity()))),
                            BigDecimal::add);
                }
            }
        }
        BigDecimal overhead = share(lines, b.getOverheadPercent());
        BigDecimal profit = share(lines, b.getProfitPercent());
        BigDecimal contingency = share(lines, b.getContingencyPercent());
        List<BoqCostSummary.Part> sections = new ArrayList<>();
        bySection.forEach((k, v) -> sections.add(new BoqCostSummary.Part(k, k, v)));
        List<BoqCostSummary.Part> phases = new ArrayList<>();
        byPhase.forEach(
                (k, v) ->
                        phases.add(
                                new BoqCostSummary.Part(
                                        k == null ? null : k.toString(),
                                        k == null ? null : phaseNames.get(k),
                                        v)));
        List<BoqCostSummary.Part> costs = new ArrayList<>();
        byCost.forEach((k, v) -> costs.add(new BoqCostSummary.Part(k, null, v)));
        return new BoqCostSummary(
                byKind.getOrDefault(BoQItem.Kind.MEASURED, BigDecimal.ZERO),
                byKind.getOrDefault(BoQItem.Kind.PROVISIONAL_SUM, BigDecimal.ZERO),
                byKind.getOrDefault(BoQItem.Kind.PRIME_COST, BigDecimal.ZERO),
                byKind.getOrDefault(BoQItem.Kind.DAYWORK, BigDecimal.ZERO),
                lines,
                overhead,
                profit,
                contingency,
                lines.add(overhead).add(profit).add(contingency),
                sections,
                phases,
                costs);
    }

    private static BoQItem.Kind kindOf(BoQItem i) {
        return i.getKind() == null ? BoQItem.Kind.MEASURED : i.getKind();
    }

    private static BigDecimal share(BigDecimal amount, BigDecimal pct) {
        return money(amount.multiply(percent(pct)).divide(HUNDRED));
    }

    private static BigDecimal percent(BigDecimal p) {
        return p == null ? BigDecimal.ZERO : p;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
