package com.housingplatform.admin.dto;

import java.time.LocalDateTime;
import java.util.UUID;

/** A dispute waiting for a decision. */
public record OpenDispute(
        String kind,
        UUID orderId,
        String orderNumber,
        String openedBy,
        String reason,
        LocalDateTime openedAt) {}
