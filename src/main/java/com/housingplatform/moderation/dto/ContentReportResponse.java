package com.housingplatform.moderation.dto;

import com.housingplatform.moderation.domain.ContentReport;
import java.time.LocalDateTime;
import java.util.UUID;

public record ContentReportResponse(
        UUID id,
        ContentReport.TargetType targetType,
        String targetId,
        String targetTitle,
        ContentReport.Reason reason,
        String details,
        UUID reporterUserId,
        String reporterName,
        ContentReport.Status status,
        LocalDateTime createdAt,
        LocalDateTime resolvedAt,
        String resolutionNote) {}
