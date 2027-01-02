package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.BoqRateComponent;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Data;

/** One part of what a unit of a bill line costs. */
@Data
public class BoqRateComponentRequest {
    private BoqRateComponent.Kind kind;
    private String description;
    private BigDecimal quantityPerUnit;
    private String unit;
    private BigDecimal rate;
    private UUID listingId;
}
