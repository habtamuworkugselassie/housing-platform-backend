package com.housingplatform.purchase.api.impl;

import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.purchase.api.PurchaseOrderActorResolver;
import com.housingplatform.purchase.dto.PurchaseOrderActor;
import com.housingplatform.shared.security.UserContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** See {@link PurchaseOrderActorResolver}. */
@Component
@RequiredArgsConstructor
public class PurchaseOrderActorResolverImpl implements PurchaseOrderActorResolver {

    private final RealEstateAgentRepository agentRepository;

    /** The signed-in caller, or an anonymous actor (null user id) for public endpoints. */
    @Override
    public PurchaseOrderActor currentOrAnonymous() {
        UUID userId = UserContext.getCurrentUserIdOrNull();
        if (userId == null) {
            return new PurchaseOrderActor(null, null, null, false);
        }
        return current();
    }

    @Override
    public PurchaseOrderActor current() {
        UUID userId = UserContext.getCurrentUserId();
        UUID organizationId = UserContext.getCurrentUserOrganizationId().orElse(null);
        UUID agentId = agentRepository.findByUserId(userId).map(a -> a.getId()).orElse(null);
        return new PurchaseOrderActor(userId, organizationId, agentId, UserContext.isAdmin());
    }
}
