package com.housingplatform.exhibition.service.impl;

import com.housingplatform.exhibition.domain.LiveBroadcast;
import com.housingplatform.exhibition.domain.LiveBroadcast.BroadcastStatus;
import com.housingplatform.exhibition.domain.LiveBroadcastReport;
import com.housingplatform.exhibition.domain.LiveBroadcastReport.Reason;
import com.housingplatform.exhibition.domain.LiveBroadcastReport.ReportStatus;
import com.housingplatform.exhibition.dto.LiveReportDecision;
import com.housingplatform.exhibition.dto.LiveReportRequest;
import com.housingplatform.exhibition.dto.LiveReportResponse;
import com.housingplatform.exhibition.repository.LiveBroadcastReportRepository;
import com.housingplatform.exhibition.repository.LiveBroadcastRepository;
import com.housingplatform.exhibition.service.LiveBroadcastService;
import com.housingplatform.exhibition.service.LiveReportService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LiveReportServiceImpl implements LiveReportService {

    private static final int MAX_PER_ADDRESS_PER_HOUR = 10;

    private final LiveBroadcastReportRepository reports;
    private final LiveBroadcastRepository broadcasts;
    private final LiveBroadcastService liveBroadcasts;

    @Override
    @Transactional
    public void report(UUID broadcastId, LiveReportRequest request, String ip) {
        LiveBroadcast b = find(broadcastId);
        if (b.getStatus() != BroadcastStatus.LIVE && b.getStatus() != BroadcastStatus.ENDED) {
            throw new BusinessException("This broadcast is not being shown.");
        }
        Reason reason = parseReason(request.reason());
        String details = request.details() == null ? null : request.details().trim();
        if (reason == Reason.OTHER && (details == null || details.isEmpty())) {
            throw new BusinessException("Tell us what is wrong with this broadcast.");
        }
        UUID userId = UserContext.getCurrentUserIdOrNull();
        // A second report from the same account while the first is open adds nothing: accept it
        // quietly so the viewer is not told off for caring.
        if (userId != null
                && reports.existsByBroadcastIdAndReporterUserIdAndStatus(
                        broadcastId, userId, ReportStatus.OPEN)) {
            return;
        }
        if (ip != null
                && reports.countByReporterIpAndCreatedAtAfter(ip, LocalDateTime.now().minusHours(1))
                        >= MAX_PER_ADDRESS_PER_HOUR) {
            throw new BusinessException(
                    "You have sent several reports already. We are looking at them.");
        }
        reports.save(
                LiveBroadcastReport.builder()
                        .broadcastId(broadcastId)
                        .reason(reason)
                        .details(details == null || details.isEmpty() ? null : details)
                        .reporterUserId(userId)
                        .reporterIp(ip)
                        .status(ReportStatus.OPEN)
                        .build());
    }

    @Override
    @Transactional(readOnly = true)
    public List<LiveReportResponse> list(boolean openOnly) {
        List<LiveBroadcastReport> found =
                openOnly
                        ? reports.findByStatusOrderByCreatedAtDesc(ReportStatus.OPEN)
                        : reports.findTop200ByOrderByCreatedAtDesc();
        Map<UUID, LiveBroadcast> byId = new HashMap<>();
        broadcasts
                .findAllById(
                        found.stream()
                                .map(LiveBroadcastReport::getBroadcastId)
                                .collect(Collectors.toSet()))
                .forEach(b -> byId.put(b.getId(), b));
        return found.stream()
                .map(r -> LiveReportResponse.from(r, byId.get(r.getBroadcastId())))
                .toList();
    }

    @Override
    @Transactional
    public LiveReportResponse decide(UUID reportId, LiveReportDecision decision) {
        LiveBroadcastReport report =
                reports.findById(reportId)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Broadcast report", reportId));
        if (report.getStatus() != ReportStatus.OPEN) {
            throw new BusinessException("This report has already been closed.");
        }
        String note = decision.note() == null ? null : decision.note().trim();
        UUID admin = UserContext.getCurrentUserIdOrNull();
        LocalDateTime now = LocalDateTime.now();
        if (!decision.takeDown()) {
            close(report, ReportStatus.DISMISSED, note, admin, now);
            reports.save(report);
            return LiveReportResponse.from(report, find(report.getBroadcastId()));
        }
        LiveBroadcast b = find(report.getBroadcastId());
        if (b.getStatus() == BroadcastStatus.LIVE) {
            liveBroadcasts.end(b.getId());
            b = find(b.getId());
        }
        // The replay list shows ended broadcasts that have a recording: without the address it
        // is no longer offered to anyone. The file itself is left for the record.
        if (b.getRecordingUrl() != null) {
            b.setRecordingUrl(null);
            broadcasts.save(b);
        }
        for (LiveBroadcastReport open :
                reports.findByBroadcastIdAndStatus(b.getId(), ReportStatus.OPEN)) {
            close(open, ReportStatus.ACTIONED, note, admin, now);
            reports.save(open);
        }
        return LiveReportResponse.from(
                reports.findById(reportId).orElse(report), find(report.getBroadcastId()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Long> openCounts(Collection<UUID> broadcastIds) {
        if (broadcastIds == null || broadcastIds.isEmpty()) {
            return Map.of();
        }
        return reports.findByBroadcastIdInAndStatus(broadcastIds, ReportStatus.OPEN).stream()
                .collect(
                        Collectors.groupingBy(
                                LiveBroadcastReport::getBroadcastId, Collectors.counting()));
    }

    private static void close(
            LiveBroadcastReport r, ReportStatus status, String note, UUID admin, LocalDateTime at) {
        r.setStatus(status);
        r.setResolutionNote(note == null || note.isEmpty() ? null : note);
        r.setResolvedBy(admin);
        r.setResolvedAt(at);
    }

    private LiveBroadcast find(UUID id) {
        return broadcasts
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Live broadcast", id));
    }

    private static Reason parseReason(String reason) {
        try {
            return Reason.valueOf(reason.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Choose one of the reasons listed.");
        }
    }
}
