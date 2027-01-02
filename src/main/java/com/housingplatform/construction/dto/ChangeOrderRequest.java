package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ConstructionChangeOrder;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Data;

@Data
public class ChangeOrderRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 255)
    private String title;

    @NotBlank(message = "Describe the change")
    private String description;

    private ConstructionChangeOrder.Reason reason;

    /** What it adds to the cost; negative when it saves money. */
    @NotNull(message = "Enter the cost change (0 for none)")
    private BigDecimal costImpact;

    /** Days it adds; negative when it saves time. */
    private Integer timeImpactDays;

    private UUID phaseId;
}
