package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.BoqRateComponent;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BoqRateComponentResponse {
    private UUID id;
    private BoqRateComponent.Kind kind;
    private String description;
    private BigDecimal quantityPerUnit;
    private String unit;
    private BigDecimal rate;
    private UUID listingId;
    private Integer sequence;
}
