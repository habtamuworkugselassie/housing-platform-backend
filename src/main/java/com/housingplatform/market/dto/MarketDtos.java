package com.housingplatform.market.dto;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

public final class MarketDtos {
    private MarketDtos() {}

    /** One attribute a category describes its listings with. */
    @Data
    @Builder
    public static class AttributeDef {
        public enum Type {
            NUMBER,
            TEXT,
            ENUM,
            BOOLEAN
        }

        private String key;
        private String labelEn;
        private String labelAm;
        private Type type;
        private String unit;
        private List<String> options;
        private boolean required;

        /** Shown in the compare table. */
        private boolean comparable;

        /** Offered as a facet on the browse page. */
        private boolean filterable;
    }

    @Data
    @Builder
    public static class CategoryResponse {
        private UUID id;
        private UUID parentId;
        private String slug;
        private String nameEn;
        private String nameAm;
        private MarketCategory.Kind kind;
        private List<Organization.OrganizationType> allowedOrgTypes;
        private String baseUnit;
        private List<AttributeDef> attributes;
        private boolean tenderable;
        private int sortOrder;
        private boolean active;
        private long publishedCount;
        private List<CategoryResponse> children;
    }

    @Data
    public static class CategoryRequest {
        private UUID parentId;
        private String slug;
        @NotBlank private String nameEn;
        private String nameAm;
        private MarketCategory.Kind kind;
        private List<Organization.OrganizationType> allowedOrgTypes;
        private String baseUnit;
        private List<AttributeDef> attributes;
        private Boolean tenderable;
        private Integer sortOrder;
        private Boolean active;
    }

    @Data
    @Builder
    public static class ImageResponse {
        private UUID id;
        private String imageUrl;
        private String caption;
        private Integer displayOrder;
        private Boolean isPrimary;
    }

    @Data
    @Builder
    public static class DocumentResponse {
        private UUID id;
        private String url;
        private String fileName;
        private String caption;
        private String contentType;
        private Integer displayOrder;
    }

    @Data
    @Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class ReturnPolicyDto {
        @jakarta.validation.constraints.NotNull private Organization.ReturnPolicy type;

        @jakarta.validation.constraints.Min(1)
        @jakarta.validation.constraints.Max(90)
        private Integer windowDays;

        private Organization.ReturnFees fees;

        @jakarta.validation.constraints.Size(max = 500)
        private String notes;
    }

    @Data
    @Builder
    public static class SellerSummary {
        private UUID id;
        private String name;
        private String slug;
        private Organization.OrganizationType type;
        private String city;
        private String logoUrl;
        private boolean verified;
        private String verificationLevel;
        private boolean sample;
        private Double averageRating;
        private Integer reviewCount;
    }

    @Data
    @Builder
    public static class ListingResponse {
        private UUID id;
        private String slug;
        private MarketCategory.Kind kind;
        private UUID categoryId;
        private String categorySlug;
        private String categoryNameEn;
        private String categoryNameAm;
        private String baseUnit;
        private String title;
        private String descriptionEn;
        private String descriptionAm;
        private MarketListing.PriceModel priceModel;
        private BigDecimal unitPrice;
        private BigDecimal priceFrom;
        private BigDecimal priceTo;
        private String currency;
        private String unit;
        private boolean vatInclusive;
        private BigDecimal minOrderQty;
        private BigDecimal stockQty;
        private Integer leadTimeDays;
        private BigDecimal deliveryFee;
        private Integer deliveryDays;
        private List<String> deliveryAreas;
        private String serviceArea;
        private String brand;
        private MarketListing.Status status;
        private boolean featured;
        private boolean sample;
        private long viewCount;
        private long enquiryCount;
        private BigDecimal ratingAvg;
        private int ratingCount;
        private Map<String, Object> attributes;
        private List<ImageResponse> images;
        private List<DocumentResponse> documents;
        private String scopeOfWork;
        private String deliverables;
        private String professionalLicence;
        private Integer yearsExperience;
        private String portfolioUrl;
        private SellerSummary seller;
        private ReturnPolicyDto returnPolicy;
        private LocalDateTime publishedAt;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    public static class ListingRequest {
        @NotNull private UUID categoryId;
        @NotBlank private String title;
        private String descriptionEn;
        private String descriptionAm;
        private MarketListing.PriceModel priceModel;
        private BigDecimal unitPrice;
        private BigDecimal priceFrom;
        private BigDecimal priceTo;
        private String currency;
        private String unit;
        private Boolean vatInclusive;
        private BigDecimal minOrderQty;
        private BigDecimal stockQty;
        private Integer leadTimeDays;
        private BigDecimal deliveryFee;
        private Integer deliveryDays;
        private List<String> deliveryAreas;
        private String serviceArea;
        private String brand;
        private String scopeOfWork;
        private String deliverables;
        private String professionalLicence;
        private Integer yearsExperience;
        private String portfolioUrl;

        /** Admin only: the organization the listing is created for. Ignored for sellers. */
        private UUID organizationId;

        private Map<String, Object> attributes;

        /** When true the seller wants the listing live straight away (subject to review rules). */
        private Boolean publish;
    }

    /** Bulk price change for a seller's listings. */
    @Data
    public static class BulkPriceRequest {
        private List<UUID> ids;

        /** Percentage change, e.g. 5 or -10; applied to unitPrice / priceFrom / priceTo. */
        private BigDecimal percent;

        /** Absolute unit price to set on every selected listing (ignored when percent is set). */
        private BigDecimal unitPrice;
    }

    @Data
    public static class ModerationRequest {
        private String reason;
        private Boolean featured;
    }

    @Data
    @Builder
    public static class PricePoint {
        private LocalDateTime recordedAt;
        private BigDecimal unitPrice;
        private BigDecimal priceFrom;
        private BigDecimal priceTo;
        private String currency;
    }

    /** Normalised rows for the compare page. */
    @Data
    @Builder
    public static class CompareResponse {
        private CategoryResponse category;
        private List<ListingResponse> listings;

        /** Price per base unit, VAT inclusive, keyed by listing id; null when on request. */
        private Map<UUID, BigDecimal> normalisedPrice;

        /** Listing ids with the best value per attribute key, "price", "leadTime", "rating". */
        private Map<String, UUID> best;
    }

    @Data
    @Builder
    public static class MarketSummary {
        private long products;
        private long services;
        private long sellers;
        private long categories;
    }
}
