package com.housingplatform.exhibition.dto;

import com.housingplatform.exhibition.domain.LiveBroadcast;
import com.housingplatform.exhibition.domain.LiveBroadcastReport;
import java.time.LocalDateTime;
import java.util.UUID;

/** A report as an admin sees it, with the broadcast it is about. */
public record LiveReportResponse(
        UUID id,
        UUID broadcastId,
        String broadcastTitle,
        String broadcasterName,
        String companyName,
        String broadcastStatus,
        String reason,
        String details,
        UUID reporterUserId,
        String status,
        String resolutionNote,
        LocalDateTime resolvedAt,
        LocalDateTime createdAt) {

    public static LiveReportResponse from(LiveBroadcastReport r, LiveBroadcast b) {
        return new LiveReportResponse(
                r.getId(),
                r.getBroadcastId(),
                b == null ? null : b.getTitle(),
                b == null ? null : b.getBroadcasterName(),
                b == null ? null : b.getCompanyName(),
                b == null || b.getStatus() == null ? null : b.getStatus().name(),
                r.getReason().name(),
                r.getDetails(),
                r.getReporterUserId(),
                r.getStatus().name(),
                r.getResolutionNote(),
                r.getResolvedAt(),
                r.getCreatedAt());
    }
}
