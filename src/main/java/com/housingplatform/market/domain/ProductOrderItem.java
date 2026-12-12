package com.housingplatform.market.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.*;

/** One line of a product order; a snapshot of the listing's title and price when ordered. */
@Entity
@Table(name = "product_order_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductOrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private ProductOrder order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "listing_id")
    private MarketListing listing;

    /** The bill-of-quantities line this item fulfils, for orders placed for a project. */
    @Column(name = "boq_item_id")
    private UUID boqItemId;

    @Column(nullable = false)
    private String title;

    @Column(length = 40)
    private String unit;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "vat_inclusive", nullable = false)
    @Builder.Default
    private boolean vatInclusive = true;

    /** Quantity x unit price, VAT inclusive. */
    @Column(name = "line_total", nullable = false, precision = 19, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private int sortOrder = 0;
}
