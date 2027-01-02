package com.housingplatform.construction.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "boq_items")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class BoQItem extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bill_of_quantities_id", nullable = false)
    private BillOfQuantities billOfQuantities;

    @Column(nullable = false)
    private String itemName;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false)
    private String unit; // e.g., KG, TON, BAG, PIECE, M2

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal quantity;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal totalPrice;

    @Column(name = "material_id")
    private UUID materialId; // Optional: link to supplier material catalog

    /** Marketplace listing the line was priced from, when picked from the catalogue. */
    @Column(name = "listing_id")
    private UUID listingId;

    /** Marketplace category of the line, set from the listing or chosen directly. */
    @Column(name = "category_id")
    private UUID categoryId;

    private Integer sequence;

    /** The trade the line belongs to ("Concrete work"), as a quantity surveyor groups a bill. */
    private String section;

    /** The line's number in the bill ("3.02"); given by the server when left blank. */
    @Column(name = "item_number")
    private String itemNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private Kind kind = Kind.MEASURED;

    /** The project phase the work belongs to, so budgets and progress follow the phases. */
    @Column(name = "phase_id")
    private UUID phaseId;

    /** Extra material to order over the measured quantity (cutting, breakage). */
    @Column(name = "wastage_percent", precision = 5, scale = 2)
    private BigDecimal wastagePercent;

    /** What one unit of the line costs, part by part; when present it sets the unit price. */
    @OneToMany(mappedBy = "item", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence ASC")
    @Builder.Default
    private List<BoqRateComponent> components = new ArrayList<>();

    /**
     * A measured line is a quantity of work. Provisional sums, prime cost sums and daywork are
     * amounts set aside, kept apart in the totals.
     */
    public enum Kind {
        MEASURED,
        PROVISIONAL_SUM,
        PRIME_COST,
        DAYWORK
    }
}
