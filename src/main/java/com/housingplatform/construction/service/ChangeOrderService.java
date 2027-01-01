package com.housingplatform.construction.service;

import com.housingplatform.construction.dto.ChangeOrderDecision;
import com.housingplatform.construction.dto.ChangeOrderRequest;
import com.housingplatform.construction.dto.ChangeOrderResponse;
import com.housingplatform.construction.dto.ProjectBudgetSummary;
import java.util.List;
import java.util.UUID;

/**
 * A construction project's change orders and the budget they revise. A change order is proposed,
 * then approved or rejected by someone other than who asked (or an admin); it is never deleted,
 * only cancelled while proposed.
 */
public interface ChangeOrderService {

    /** Newest first. */
    List<ChangeOrderResponse> getChangeOrders(UUID projectId);

    ChangeOrderResponse create(UUID projectId, ChangeOrderRequest request);

    /** Only while proposed. */
    ChangeOrderResponse update(UUID projectId, UUID changeOrderId, ChangeOrderRequest request);

    ChangeOrderResponse decide(UUID projectId, UUID changeOrderId, ChangeOrderDecision decision);

    /** Only while proposed. */
    ChangeOrderResponse cancel(UUID projectId, UUID changeOrderId);

    ProjectBudgetSummary budget(UUID projectId);
}
