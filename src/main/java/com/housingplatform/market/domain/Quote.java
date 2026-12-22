package com.housingplatform.market.domain;

import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** The seller's answer to a {@link QuoteRequest}; accepting it creates a product order. */
@Entity
@Table(name = "quotes")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class Quote extends BaseAuditEntity {

    public enum Status {
        SENT,
        ACCEPTED,
        REJECTED,
        WITHDRAWN,
        EXPIRED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quote_request_id")
    private QuoteRequest request;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal quantity;

    @Column(nullable = false, length = 10)
    @Builder.Default
    private String currency = "ETB";

    @Column(name = "vat_inclusive", nullable = false)
    @Builder.Default
    private boolean vatInclusive = true;

    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.SENT;

    @Column(name = "order_id")
    private UUID orderId;

    public BigDecimal total() {
        return unitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
    }

    public boolean isExpired() {
        return validUntil != null
                && validUntil.isBefore(com.housingplatform.shared.util.PlatformTime.today());
    }
}
