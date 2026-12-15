package com.housingplatform.ledger.repository;

import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.ledger.domain.PayoutAccount;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayoutAccountRepository extends JpaRepository<PayoutAccount, UUID> {

    Optional<PayoutAccount> findByOwnerTypeAndOwnerKey(OwnerType ownerType, String ownerKey);
}
