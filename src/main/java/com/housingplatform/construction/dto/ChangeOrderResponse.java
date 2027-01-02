package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ConstructionChangeOrder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ChangeOrderResponse {
    private UUID id;
    private UUID projectId;
    private UUID phaseId;
    private String phaseName;
    private Integer number;
    private String title;
    private String description;
    private ConstructionChangeOrder.Reason reason;
    private BigDecimal costImpact;
    private Integer timeImpactDays;
    private ConstructionChangeOrder.Status status;
    private UUID requestedBy;
    private String requesterName;
    private UUID decidedBy;
    private String deciderName;
    private LocalDateTime decidedAt;
    private String decisionNote;
    private LocalDateTime createdAt;

    /** The caller may approve or reject it: it is proposed and they did not ask for it. */
    private boolean canDecide;
}
