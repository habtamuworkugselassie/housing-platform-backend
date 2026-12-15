package com.housingplatform.ledger.service;

import com.housingplatform.ledger.dto.PayoutAccountResponse;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a seller is paid. Other modules read it to tell a buyer which account to transfer to when
 * they pay the seller directly.
 */
public interface PayoutAccounts {

    Optional<PayoutAccountResponse> ofOrganization(UUID organizationId);
}
