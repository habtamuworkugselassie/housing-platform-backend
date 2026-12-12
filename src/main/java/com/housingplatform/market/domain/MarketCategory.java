package com.housingplatform.market.domain;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * One node of the products & services category tree. Two levels are used: a group (no parent) and
 * its categories. A category carries the attribute schema its listings are described with, the
 * organization types allowed to list in it, and the base unit prices are compared in.
 */
@Entity
@Table(name = "market_categories")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class MarketCategory extends BaseAuditEntity {

    public enum Kind {
        PRODUCT,
        SERVICE
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private MarketCategory parent;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    @Column(name = "name_en", nullable = false)
    private String nameEn;

    @Column(name = "name_am")
    private String nameAm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Kind kind = Kind.PRODUCT;

    /** Comma-separated {@link Organization.OrganizationType} names. */
    @Column(name = "allowed_org_types", nullable = false, length = 500)
    @Builder.Default
    private String allowedOrgTypes = "SUPPLIER";

    @Column(name = "base_unit", length = 40)
    private String baseUnit;

    /** JSON array of attribute definitions; see {@code MarketDtos.AttributeDef}. */
    @Column(name = "attribute_schema", columnDefinition = "TEXT")
    private String attributeSchema;

    @Column(nullable = false)
    @Builder.Default
    private boolean tenderable = false;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private int sortOrder = 0;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "legacy_subcategory_id")
    private UUID legacySubcategoryId;

    public Set<Organization.OrganizationType> allowedTypes() {
        if (allowedOrgTypes == null || allowedOrgTypes.isBlank()) return Set.of();
        return Arrays.stream(allowedOrgTypes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Organization.OrganizationType::fromValue)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public boolean allows(Organization.OrganizationType type) {
        return type != null && allowedTypes().contains(type);
    }

    public boolean isGroup() {
        return parent == null;
    }
}
