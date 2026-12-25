package com.housingplatform.identity.repository;

import com.housingplatform.identity.domain.OrganizationTinChange;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface OrganizationTinChangeRepository
        extends JpaRepository<OrganizationTinChange, UUID>,
                JpaSpecificationExecutor<OrganizationTinChange> {

    List<OrganizationTinChange> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    Optional<OrganizationTinChange> findFirstByOrganizationIdAndStatus(
            UUID organizationId, OrganizationTinChange.Status status);

    long countByStatus(OrganizationTinChange.Status status);
}
