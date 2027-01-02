package com.housingplatform.construction.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * A bill's cost, as the server computes it so no screen adds it up: the lines by kind, overhead,
 * profit and contingency on their total, and the lines' cost by section, by phase and by part
 * (material, labour, equipment, subcontract; {@code NOT_BROKEN_DOWN} for lines priced as a whole).
 */
public record BoqCostSummary(
        BigDecimal measured,
        BigDecimal provisionalSums,
        BigDecimal primeCost,
        BigDecimal daywork,
        BigDecimal lines,
        BigDecimal overhead,
        BigDecimal profit,
        BigDecimal contingency,
        BigDecimal total,
        List<Part> bySection,
        List<Part> byPhase,
        List<Part> byCost) {

    /** {@code key} is the section, the phase id or the part's kind; null for lines without one. */
    public record Part(String key, String label, BigDecimal amount) {}
}
