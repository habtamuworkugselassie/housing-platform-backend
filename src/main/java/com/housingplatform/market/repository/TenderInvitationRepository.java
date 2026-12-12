package com.housingplatform.market.repository;

import com.housingplatform.market.domain.TenderInvitation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TenderInvitationRepository extends JpaRepository<TenderInvitation, UUID> {
    List<TenderInvitation> findByTenderIdOrderByCreatedAtAsc(UUID tenderId);

    List<TenderInvitation> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    Optional<TenderInvitation> findByTenderIdAndOrganizationId(UUID tenderId, UUID organizationId);

    long countByTenderId(UUID tenderId);
}
