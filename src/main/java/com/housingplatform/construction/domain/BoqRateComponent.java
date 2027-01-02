package com.housingplatform.construction.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * One part of what a unit of a bill line costs (rate analysis): for one m³ of concrete, so many
 * bags of cement at their price, so many hours of a mason at theirs.
 */
@Entity
@Table(name = "boq_rate_components")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class BoqRateComponent extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "boq_item_id", nullable = false)
    private BoQItem item;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(nullable = false)
    private String description;

    /** How much of it one unit of the line takes. */
    @Column(name = "quantity_per_unit", nullable = false, precision = 14, scale = 4)
    private BigDecimal quantityPerUnit;

    private String unit;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal rate;

    /** Marketplace listing the rate was taken from, if any. */
    @Column(name = "listing_id")
    private UUID listingId;

    private Integer sequence;

    public enum Kind {
        MATERIAL,
        LABOUR,
        EQUIPMENT,
        SUBCONTRACT
    }
}
