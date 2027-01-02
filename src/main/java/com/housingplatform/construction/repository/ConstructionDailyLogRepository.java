package com.housingplatform.construction.repository;

import com.housingplatform.construction.domain.ConstructionDailyLog;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConstructionDailyLogRepository extends JpaRepository<ConstructionDailyLog, UUID> {

    @Query(
            "SELECT l FROM ConstructionDailyLog l WHERE l.project.id = :projectId ORDER BY l.logDate DESC")
    List<ConstructionDailyLog> findByProjectIdNewestFirst(@Param("projectId") UUID projectId);

    @Query(
            "SELECT l FROM ConstructionDailyLog l WHERE l.project.id = :projectId AND l.logDate = :day")
    Optional<ConstructionDailyLog> findByProjectIdAndLogDate(
            @Param("projectId") UUID projectId, @Param("day") LocalDate day);
}
