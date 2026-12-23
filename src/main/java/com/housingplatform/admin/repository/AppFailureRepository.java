package com.housingplatform.admin.repository;

import com.housingplatform.admin.domain.AppFailure;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AppFailureRepository extends JpaRepository<AppFailure, UUID> {

    /** {@code q} is lower case with the wildcards around it, or null for everything. */
    @Query(
            """
            SELECT f FROM AppFailure f
            WHERE (:kind IS NULL OR f.kind = :kind)
              AND (:q IS NULL
                   OR LOWER(f.path) LIKE :q
                   OR LOWER(f.message) LIKE :q
                   OR LOWER(f.appVersion) LIKE :q
                   OR LOWER(f.appBuild) LIKE :q
                   OR LOWER(f.osVersion) LIKE :q
                   OR LOWER(f.installId) LIKE :q)
            """)
    Page<AppFailure> search(@Param("q") String q, @Param("kind") String kind, Pageable pageable);

    @Modifying
    @Query("DELETE FROM AppFailure f WHERE f.occurredAt < :before")
    int deleteOlderThan(@Param("before") LocalDateTime before);

    @Modifying
    @Query("DELETE FROM AppFailure f")
    int deleteEverything();
}
