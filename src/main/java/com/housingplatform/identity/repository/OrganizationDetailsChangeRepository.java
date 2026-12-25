package com.housingplatform.identity.repository;

import com.housingplatform.identity.domain.OrganizationDetailsChange;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationDetailsChangeRepository
        extends JpaRepository<OrganizationDetailsChange, UUID> {

    List<OrganizationDetailsChange> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);
}
