package com.housingplatform.purchase.service.impl;

import com.housingplatform.purchase.service.PurchaseOrderExpiryJob;
import com.housingplatform.purchase.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** See {@link PurchaseOrderExpiryJob}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class PurchaseOrderExpiryJobImpl implements PurchaseOrderExpiryJob {

    private final PurchaseOrderService purchaseOrderService;

    @Override
    @Scheduled(cron = "${purchase.orders.expiry-cron:0 */15 * * * *}")
    public void expireStaleOrders() {
        int expired = purchaseOrderService.expireStaleOrders();
        if (expired > 0) {
            log.info("Expired {} purchase order(s) awaiting seller review", expired);
        }
    }
}
