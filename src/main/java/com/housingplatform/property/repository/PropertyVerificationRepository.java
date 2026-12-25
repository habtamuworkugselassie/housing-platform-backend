package com.housingplatform.property.repository;

import com.housingplatform.property.domain.PropertyVerification;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PropertyVerificationRepository
        extends JpaRepository<PropertyVerification, UUID>,
                JpaSpecificationExecutor<PropertyVerification> {

    /** The property's current case: the newest. */
    Optional<PropertyVerification> findFirstByPropertyIdOrderByCreatedAtDesc(UUID propertyId);

    Optional<PropertyVerification> findFirstByPropertyIdAndStatusOrderByCreatedAtDesc(
            UUID propertyId, PropertyVerification.Status status);

    long countByStatusIn(Collection<PropertyVerification.Status> statuses);

    List<PropertyVerification> findByStatusAndExpiresAtBefore(
            PropertyVerification.Status status, LocalDateTime when);

    /** Cases of other properties stating the same parcel and unit in the same jurisdiction. */
    @EntityGraph(attributePaths = "property")
    @Query(
            "SELECT v FROM PropertyVerification v WHERE v.jurisdictionCode = :jurisdiction"
                    + " AND v.parcelKey = :parcelKey"
                    + " AND COALESCE(v.unitNumber, '') = :unit"
                    + " AND v.property.id <> :propertyId"
                    + " AND v.status IN :statuses")
    List<PropertyVerification> findSameParcel(
            @Param("jurisdiction") String jurisdiction,
            @Param("parcelKey") String parcelKey,
            @Param("unit") String unit,
            @Param("propertyId") UUID propertyId,
            @Param("statuses") Collection<PropertyVerification.Status> statuses);
}
