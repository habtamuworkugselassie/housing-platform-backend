package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.BoQItem;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BoQItemResponse {
    private UUID id;
    private String itemName;
    private String description;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalPrice;
    private UUID materialId;
    private UUID listingId;
    private UUID categoryId;
    private Integer sequence;
    private String section;
    private String itemNumber;
    private BoQItem.Kind kind;
    private UUID phaseId;
    private String phaseName;
    private BigDecimal wastagePercent;
    private List<BoqRateComponentResponse> components;

    // Catalogue snapshot, filled when the line is linked to a listing.
    private String listingTitle;
    private String listingSlug;
    private String sellerName;
    private String categoryName;

    /** The listing's price today, VAT inclusive, per its unit; null if it is no longer priced. */
    private BigDecimal currentUnitPrice;

    /** True while the listing is published; a line keeps its link when the listing goes away. */
    private Boolean listingAvailable;

    /** Quantity on supplier orders so far (rejected and cancelled orders do not count). */
    private BigDecimal orderedQuantity;

    /** Quantity on orders already delivered. */
    private BigDecimal deliveredQuantity;
}
