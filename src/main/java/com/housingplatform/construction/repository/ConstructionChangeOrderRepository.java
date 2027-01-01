package com.housingplatform.construction.repository;

import com.housingplatform.construction.domain.ConstructionChangeOrder;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConstructionChangeOrderRepository
        extends JpaRepository<ConstructionChangeOrder, UUID> {

    @Query(
            "SELECT c FROM ConstructionChangeOrder c WHERE c.project.id = :projectId ORDER BY c.number DESC")
    List<ConstructionChangeOrder> findByProjectIdNewestFirst(@Param("projectId") UUID projectId);

    @Query(
            "SELECT COALESCE(MAX(c.number), 0) FROM ConstructionChangeOrder c WHERE c.project.id = :projectId")
    int maxNumber(@Param("projectId") UUID projectId);
}
