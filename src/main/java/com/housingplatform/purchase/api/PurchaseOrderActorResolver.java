package com.housingplatform.purchase.api;

import com.housingplatform.purchase.dto.PurchaseOrderActor;

/** Builds the {@link PurchaseOrderActor} for the current request from the security context. */
public interface PurchaseOrderActorResolver {

    /** The signed-in caller, or an anonymous actor (null user id) for public endpoints. */
    PurchaseOrderActor currentOrAnonymous();

    PurchaseOrderActor current();
}
