package com.housingplatform.market.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * One attribute value of a listing (e.g. {@code grade = 42.5N}). Numbers are stored in both columns
 * so facets can match text and ranges can compare numbers, on Postgres and on H2 alike.
 */
@Entity
@Table(name = "market_listing_attributes")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class MarketListingAttribute extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "listing_id")
    private MarketListing listing;

    @Column(name = "attr_key", nullable = false, length = 80)
    private String attrKey;

    @Column(name = "value_text", length = 500)
    private String valueText;

    @Column(name = "value_number", precision = 19, scale = 4)
    private BigDecimal valueNumber;
}
