package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.BillOfQuantities;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BillOfQuantitiesResponse {
    private UUID id;
    private UUID propertyId;
    private UUID projectId;
    private String name;
    private String description;
    private BillOfQuantities.BoQStatus status;
    private BigDecimal totalEstimatedCost;
    private List<BoQItemResponse> items;
    private BigDecimal overheadPercent;
    private BigDecimal profitPercent;
    private BigDecimal contingencyPercent;
    private UUID preparedBy;
    private UUID approvedBy;
    private LocalDateTime approvedAt;

    /**
     * True when the caller may approve it: a draft, and not the one who prepared it (an admin may).
     */
    private Boolean canApprove;

    /**
     * The bill's totals by kind, section, phase and part of cost, with overhead, profit and
     * contingency.
     */
    private BoqCostSummary summary;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
