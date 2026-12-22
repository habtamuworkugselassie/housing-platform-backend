package com.housingplatform.market.repository;

import com.housingplatform.market.domain.Tender;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface TenderRepository
        extends JpaRepository<Tender, UUID>, JpaSpecificationExecutor<Tender> {
    Optional<Tender> findByReference(String reference);

    boolean existsByReference(String reference);

    List<Tender> findByDeveloperIdOrderByUpdatedAtDesc(UUID developerId);

    long countByStatusAndVisibility(Tender.Status status, Tender.Visibility visibility);

    List<Tender> findByStatusAndSubmissionDeadlineBefore(Tender.Status status, LocalDateTime at);

    List<Tender> findByStatusAndSubmissionDeadlineAfter(Tender.Status status, LocalDateTime at);

    List<Tender> findByStatusAndOpeningAtBefore(Tender.Status status, LocalDateTime at);

    List<Tender> findByStatusAndReminderSentFalseAndSubmissionDeadlineBetween(
            Tender.Status status, LocalDateTime from, LocalDateTime to);

    @Modifying
    @Query("update Tender t set t.viewCount = t.viewCount + 1 where t.id = :id")
    void incrementViews(@Param("id") UUID id);
}
