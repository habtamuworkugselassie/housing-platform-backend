package com.housingplatform.admin.dto;

import java.math.BigDecimal;

/**
 * @param resolution what was decided, shown to both sides
 * @param refundAmount marketplace orders only: money to send back to the buyer, if any
 */
public record DisputeResolutionRequest(String resolution, BigDecimal refundAmount) {}
