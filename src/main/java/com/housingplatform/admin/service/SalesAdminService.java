package com.housingplatform.admin.service;

import com.housingplatform.admin.dto.OpenDispute;
import com.housingplatform.admin.dto.RefundOwed;
import java.util.List;
import java.util.UUID;

/**
 * The platform team's view of sales that were cancelled, returned or disputed, across property
 * orders and marketplace orders: what is owed back to buyers and which problems wait for a
 * decision.
 */
public interface SalesAdminService {

    /** Everything owed back to buyers and not yet sent, oldest first. */
    List<RefundOwed> refundsOwed();

    /** Records that a refunded property balance payment was sent back. */
    void balanceRefundSent(UUID paymentId, String reference);

    /** Disputes waiting for a decision, oldest first. */
    List<OpenDispute> openDisputes();
}
