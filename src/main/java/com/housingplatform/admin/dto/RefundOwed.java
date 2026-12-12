package com.housingplatform.admin.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** One amount owed back to a buyer, whatever kind of sale it came from. */
public record RefundOwed(
        String kind,
        UUID orderId,
        String orderNumber,
        UUID paymentId,
        BigDecimal amount,
        String currency,
        String buyerContact,
        String refundAccount,
        LocalDateTime since) {}
