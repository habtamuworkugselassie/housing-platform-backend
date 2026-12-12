package com.housingplatform.market.domain;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** A product or a service an organization offers on the marketplace. */
@Entity
@Table(name = "market_listings")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class MarketListing extends BaseAuditEntity {

    public enum PriceModel {
        /** One price for the whole item or job. */
        FIXED,
        /** Price per {@link #unit}. */
        PER_UNIT,
        /** From–to range; exact price on quote. */
        RANGE,
        /** No public price. */
        ON_REQUEST
    }

    public enum Status {
        DRAFT,
        PENDING_REVIEW,
        PUBLISHED,
        PAUSED,
        ARCHIVED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id")
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private MarketCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MarketCategory.Kind kind;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, unique = true, length = 160)
    private String slug;

    @Column(name = "description_en", columnDefinition = "TEXT")
    private String descriptionEn;

    @Column(name = "description_am", columnDefinition = "TEXT")
    private String descriptionAm;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_model", nullable = false, length = 20)
    @Builder.Default
    private PriceModel priceModel = PriceModel.PER_UNIT;

    @Column(name = "unit_price", precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "price_from", precision = 19, scale = 2)
    private BigDecimal priceFrom;

    @Column(name = "price_to", precision = 19, scale = 2)
    private BigDecimal priceTo;

    @Column(nullable = false, length = 10)
    @Builder.Default
    private String currency = "ETB";

    @Column(length = 40)
    private String unit;

    @Column(name = "vat_inclusive", nullable = false)
    @Builder.Default
    private boolean vatInclusive = true;

    @Column(name = "min_order_qty", precision = 19, scale = 2)
    private BigDecimal minOrderQty;

    @Column(name = "stock_qty", precision = 19, scale = 2)
    private BigDecimal stockQty;

    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    /**
     * Flat delivery charge per order in the listing currency; 0 is free delivery, null is quoted
     * per order.
     */
    @Column(name = "delivery_fee", precision = 19, scale = 2)
    private BigDecimal deliveryFee;

    /** Days in transit once the order is dispatched; null when the seller has not stated it. */
    @Column(name = "delivery_days")
    private Integer deliveryDays;

    /** Comma-separated region names the seller delivers to. */
    @Column(name = "delivery_areas", length = 500)
    private String deliveryAreas;

    @Column(name = "service_area")
    private String serviceArea;

    private String brand;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.DRAFT;

    @Column(nullable = false)
    @Builder.Default
    private boolean featured = false;

    @Column(name = "view_count", nullable = false)
    @Builder.Default
    private long viewCount = 0;

    @Column(name = "enquiry_count", nullable = false)
    @Builder.Default
    private long enquiryCount = 0;

    @Column(name = "rating_avg", precision = 3, scale = 2)
    private BigDecimal ratingAvg;

    @Column(name = "rating_count", nullable = false)
    @Builder.Default
    private int ratingCount = 0;

    /** Supplier material this listing was migrated from (construction module still reads it). */
    @Column(name = "material_id")
    private UUID materialId;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @OneToMany(mappedBy = "listing", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("attrKey ASC")
    @Builder.Default
    private List<MarketListingAttribute> attributes = new ArrayList<>();

    /** Service listings only: what the engagement covers, in the seller's words. */
    @Column(name = "scope_of_work", columnDefinition = "TEXT")
    private String scopeOfWork;

    /** Service listings only: what the client receives (drawings, reports, site visits...). */
    @Column(columnDefinition = "TEXT")
    private String deliverables;

    /** Professional licence or registration number of the firm or lead engineer. */
    @Column(name = "professional_licence", length = 100)
    private String professionalLicence;

    @Column(name = "years_experience")
    private Integer yearsExperience;

    @Column(name = "portfolio_url", length = 500)
    private String portfolioUrl;

    /** Every attachment owned by the listing: photos and documents alike. */
    @OneToMany(mappedBy = "listing", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("displayOrder ASC")
    @Builder.Default
    private List<MediaAttachment> images = new ArrayList<>();

    public List<MediaAttachment> photos() {
        return images.stream()
                .filter(m -> m.getMediaKind() != MediaAttachment.MediaKind.DOCUMENT)
                .toList();
    }

    public List<MediaAttachment> documents() {
        return images.stream()
                .filter(m -> m.getMediaKind() == MediaAttachment.MediaKind.DOCUMENT)
                .toList();
    }

    public boolean isPublic() {
        return status == Status.PUBLISHED;
    }
}
