package com.housingplatform.purchase.service;

import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseAgreementIssuedEvent;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseDepositPaidEvent;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseOrderCreatedEvent;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseOrderStatusChangedEvent;

/**
 * Fans purchase-order events out to the people involved. Runs after commit and asynchronously, so a
 * notification failure can never roll an order back.
 */
public interface PurchaseOrderNotificationListener {

    void onCreated(PurchaseOrderCreatedEvent event);

    void onStatusChanged(PurchaseOrderStatusChangedEvent event);

    void onAgreementIssued(PurchaseAgreementIssuedEvent event);

    void onDepositPaid(PurchaseDepositPaidEvent event);
}
