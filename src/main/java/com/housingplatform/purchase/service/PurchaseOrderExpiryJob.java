package com.housingplatform.purchase.service;

/** Expires purchase orders the seller never answered. */
public interface PurchaseOrderExpiryJob {

    void expireStaleOrders();
}
