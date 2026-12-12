package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.MarketListingAttribute;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** JPA criteria for the public listing search; portable between Postgres and the H2 test db. */
public final class MarketListingSpecs {
    private MarketListingSpecs() {}

    public static Specification<MarketListing> published() {
        return (root, q, cb) -> cb.equal(root.get("status"), MarketListing.Status.PUBLISHED);
    }

    public static Specification<MarketListing> kind(MarketCategory.Kind kind) {
        return (root, q, cb) -> cb.equal(root.get("kind"), kind);
    }

    public static Specification<MarketListing> categoryIn(Collection<UUID> ids) {
        return (root, q, cb) -> root.get("category").get("id").in(ids);
    }

    public static Specification<MarketListing> organization(UUID organizationId) {
        return (root, q, cb) -> cb.equal(root.get("organization").get("id"), organizationId);
    }

    public static Specification<MarketListing> text(String text) {
        String like = "%" + text.toLowerCase() + "%";
        return (root, q, cb) -> {
            Join<MarketListing, Organization> org = root.join("organization");
            return cb.or(
                    cb.like(cb.lower(root.get("title")), like),
                    cb.like(cb.lower(cb.coalesce(root.get("descriptionEn"), "")), like),
                    cb.like(cb.lower(cb.coalesce(root.get("brand"), "")), like),
                    cb.like(cb.lower(org.get("name")), like));
        };
    }

    public static Specification<MarketListing> priceBetween(BigDecimal min, BigDecimal max) {
        return (root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            // unitPrice for fixed/per-unit, priceFrom for ranges
            var price =
                    cb.coalesce(
                            root.<BigDecimal>get("unitPrice"), root.<BigDecimal>get("priceFrom"));
            if (min != null) ps.add(cb.greaterThanOrEqualTo(price, min));
            if (max != null) ps.add(cb.lessThanOrEqualTo(price, max));
            return cb.and(ps.toArray(Predicate[]::new));
        };
    }

    public static Specification<MarketListing> verifiedSeller() {
        return (root, q, cb) -> {
            Join<MarketListing, Organization> org = root.join("organization");
            return cb.and(
                    cb.equal(org.get("status"), Organization.OrganizationStatus.APPROVED),
                    cb.or(
                            cb.equal(
                                    org.get("businessRegistrationReviewStatus"),
                                    com.housingplatform.identity.domain
                                            .OrganizationDocumentReviewStatus.APPROVED),
                            cb.equal(
                                    org.get("licenseReviewStatus"),
                                    com.housingplatform.identity.domain
                                            .OrganizationDocumentReviewStatus.APPROVED)));
        };
    }

    public static Specification<MarketListing> inStock() {
        return (root, q, cb) ->
                cb.or(
                        cb.isNull(root.get("stockQty")),
                        cb.greaterThan(root.get("stockQty"), BigDecimal.ZERO));
    }

    public static Specification<MarketListing> deliversTo(String region) {
        String like = "%" + region.toLowerCase() + "%";
        return (root, q, cb) ->
                cb.or(
                        cb.isNull(root.get("deliveryAreas")),
                        cb.like(cb.lower(root.get("deliveryAreas")), like),
                        cb.like(cb.lower(cb.coalesce(root.get("serviceArea"), "")), like));
    }

    /** Matches {@code key=value}; numeric ranges are written {@code min..max}. */
    public static Specification<MarketListing> attribute(String key, String value) {
        return (root, q, cb) -> {
            Subquery<UUID> sq = q.subquery(UUID.class);
            var a = sq.from(MarketListingAttribute.class);
            Predicate keyMatch = cb.equal(a.get("attrKey"), key);
            Predicate valueMatch;
            int dots = value.indexOf("..");
            if (dots >= 0) {
                String lo = value.substring(0, dots).trim();
                String hi = value.substring(dots + 2).trim();
                List<Predicate> ps = new ArrayList<>();
                if (!lo.isEmpty())
                    ps.add(cb.greaterThanOrEqualTo(a.get("valueNumber"), new BigDecimal(lo)));
                if (!hi.isEmpty())
                    ps.add(cb.lessThanOrEqualTo(a.get("valueNumber"), new BigDecimal(hi)));
                valueMatch = cb.and(ps.toArray(Predicate[]::new));
            } else {
                List<Predicate> any = new ArrayList<>();
                for (String v : value.split("\\|"))
                    any.add(cb.equal(cb.lower(a.get("valueText")), v.trim().toLowerCase()));
                valueMatch = cb.or(any.toArray(Predicate[]::new));
            }
            sq.select(a.get("listing").get("id")).where(keyMatch, valueMatch);
            return root.get("id").in(sq);
        };
    }
}
