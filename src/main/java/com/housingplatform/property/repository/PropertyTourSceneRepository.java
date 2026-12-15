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

    List<PropertyTourScene> findByBuildingIdOrderBySortOrderAscCreatedAtAsc(UUID buildingId);

    Optional<PropertyTourScene> findByIdAndBuildingId(UUID id, UUID buildingId);

    long countByBuildingId(UUID buildingId);

    boolean existsByBuildingId(UUID buildingId);

    /** Which of these properties have at least one tour scene, in one query. */
    @org.springframework.data.jpa.repository.Query(
            "SELECT DISTINCT s.property.id FROM PropertyTourScene s WHERE s.property.id IN :ids")
    java.util.List<UUID> findPropertyIdsWithScenes(
            @org.springframework.data.repository.query.Param("ids") java.util.Collection<UUID> ids);
}
