package com.housingplatform.market.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** A price a listing carried at some point; written on every price change. */
@Entity
@Table(name = "market_listing_price_history")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class MarketListingPriceHistory extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "listing_id")
    private MarketListing listing;

    @Column(name = "unit_price", precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "price_from", precision = 19, scale = 2)
    private BigDecimal priceFrom;

    @Column(name = "price_to", precision = 19, scale = 2)
    private BigDecimal priceTo;

    @Column(nullable = false, length = 10)
    @Builder.Default
    private String currency = "ETB";

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;
}
