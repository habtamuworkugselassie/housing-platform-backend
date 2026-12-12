package com.housingplatform.construction.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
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
}
