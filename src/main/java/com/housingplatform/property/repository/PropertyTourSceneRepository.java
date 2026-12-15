package com.housingplatform.property.repository;

import com.housingplatform.property.domain.PropertyTourScene;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PropertyTourSceneRepository extends JpaRepository<PropertyTourScene, UUID> {

    List<PropertyTourScene> findByPropertyIdOrderBySortOrderAscCreatedAtAsc(UUID propertyId);

    Optional<PropertyTourScene> findByIdAndPropertyId(UUID id, UUID propertyId);

    long countByPropertyId(UUID propertyId);

    boolean existsByPropertyId(UUID propertyId);
}
