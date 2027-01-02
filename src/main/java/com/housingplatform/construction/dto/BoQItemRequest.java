package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.BoQItem;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Data;

@Data
public class BoQItemRequest {

    /** Required unless {@code listingId} is set, in which case the listing title is used. */
    private String itemName;

    private String description;

    /** Required unless {@code listingId} is set, in which case the listing's unit is used. */
    private String unit;

    @NotNull(message = "Quantity is required")
    private BigDecimal quantity;

    /**
     * Required unless {@code listingId} is set, in which case the listing's current price is used.
     */
    private BigDecimal unitPrice;

    private UUID materialId;

    /** Marketplace listing the line is priced from. */
    private UUID listingId;

    private UUID categoryId;
    private Integer sequence;
    private String section;

    /** Blank: the server numbers the line in its section. */
    private String itemNumber;

    /** Blank: measured work. */
    private BoQItem.Kind kind;

    /** A phase of the bill's project. */
    private UUID phaseId;

    private BigDecimal wastagePercent;

    /** What one unit costs, part by part; when given, it sets the unit price. */
    private List<BoqRateComponentRequest> components;
}
