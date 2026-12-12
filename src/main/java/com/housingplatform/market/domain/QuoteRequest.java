package com.housingplatform.market.domain;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** A buyer asks the seller of a listing for a price (RFQ). */
@Entity
@Table(name = "quote_requests")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class QuoteRequest extends BaseAuditEntity {

    public enum Status {
        OPEN,
        QUOTED,
        ACCEPTED,
        DECLINED,
        CANCELLED,
        EXPIRED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "listing_id")
    private MarketListing listing;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_org_id")
    private Organization seller;

    @Column(name = "buyer_user_id", nullable = false)
    private UUID buyerUserId;

    @Column(name = "buyer_org_id")
    private UUID buyerOrgId;

    @Column(precision = 19, scale = 2)
    private BigDecimal quantity;

    @Column(length = 40)
    private String unit;

    @Column(columnDefinition = "TEXT")
    private String message;

    @Column(name = "delivery_region")
    private String deliveryRegion;

    @Column(name = "needed_by")
    private LocalDate neededBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.OPEN;

    @Column(name = "decline_reason", length = 500)
    private String declineReason;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @OneToMany(mappedBy = "request", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt DESC")
    @Builder.Default
    private List<Quote> quotes = new ArrayList<>();
}
