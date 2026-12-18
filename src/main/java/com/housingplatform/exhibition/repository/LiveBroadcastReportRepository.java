package com.housingplatform.exhibition.repository;

import com.housingplatform.exhibition.domain.LiveBroadcastReport;
import com.housingplatform.exhibition.domain.LiveBroadcastReport.ReportStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LiveBroadcastReportRepository extends JpaRepository<LiveBroadcastReport, UUID> {

    List<LiveBroadcastReport> findByStatusOrderByCreatedAtDesc(ReportStatus status);

    List<LiveBroadcastReport> findTop200ByOrderByCreatedAtDesc();

    List<LiveBroadcastReport> findByBroadcastIdAndStatus(UUID broadcastId, ReportStatus status);

    List<LiveBroadcastReport> findByBroadcastIdInAndStatus(
            Collection<UUID> broadcastIds, ReportStatus status);

    boolean existsByBroadcastIdAndReporterUserIdAndStatus(
            UUID broadcastId, UUID reporterUserId, ReportStatus status);

    /** Abuse guard: recent reports from one address. */
    long countByReporterIpAndCreatedAtAfter(String reporterIp, LocalDateTime after);
}
