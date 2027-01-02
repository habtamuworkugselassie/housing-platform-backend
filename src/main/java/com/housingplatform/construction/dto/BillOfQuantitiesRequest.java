package com.housingplatform.construction.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Data;

@Data
public class BillOfQuantitiesRequest {

    @NotBlank(message = "BoQ name is required")
    private String name;

    private String description;

    private UUID propertyId;
    private UUID projectId;

    /** Added on top of the lines' total, in percent; empty is none. */
    private BigDecimal overheadPercent;

    private BigDecimal profitPercent;
    private BigDecimal contingencyPercent;

    @NotNull(message = "Items are required")
    private List<BoQItemRequest> items;
}
