package com.housingplatform.market.service;

import com.housingplatform.market.dto.MarketOrderDtos.*;

/**
 * Orders the materials of a construction project's bill of quantities straight from the suppliers
 * whose listings the lines are linked to: one marketplace order per supplier, tied to the project,
 * the bill and each line so progress shows on the bill.
 */
public interface BoqOrderService {

    BoqOrderResponse order(BoqOrderRequest r);
}
