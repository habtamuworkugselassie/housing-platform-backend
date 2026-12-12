package com.housingplatform.shared.seo;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.property.domain.Property;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The newest public records of each kind, as (label, URL path) pairs, for the crawler version of
 * the list pages. The visibility rules are the ones the sitemap and the public API apply: approved
 * organizations only, available properties, published listings, public tenders that are past draft.
 */
@Component
@RequiredArgsConstructor
public class PublicIndex {
    private static final Logger log = LoggerFactory.getLogger(PublicIndex.class);
    public static final int LIMIT = 48;

    public record Item(String label, String path) {}

    private final JdbcTemplate jdbc;

    public List<Item> organizations(Collection<Organization.OrganizationType> types) {
        String in = types.stream().map(t -> "?").collect(Collectors.joining(","));
        Object[] args = new Object[types.size() + 2];
        args[0] = Organization.OrganizationStatus.APPROVED.name();
        int i = 1;
        for (Organization.OrganizationType t : types) args[i++] = t.name();
        args[i] = LIMIT;
        return query(
                "SELECT id::varchar AS k, name AS label FROM organizations WHERE status = ? AND type IN ("
                        + in
                        + ") ORDER BY updated_at DESC LIMIT ?",
                "/organizations/",
                args);
    }

    public List<Item> listings(MarketCategory.Kind kind) {
        return query(
                "SELECT l.slug AS k, l.title AS label FROM market_listings l JOIN organizations o ON o.id = l.organization_id"
                        + " WHERE l.status = ? AND o.status = ? AND l.kind = ? ORDER BY l.featured DESC, l.updated_at DESC LIMIT ?",
                "/marketplace/listings/",
                MarketListing.Status.PUBLISHED.name(),
                Organization.OrganizationStatus.APPROVED.name(),
                kind.name(),
                LIMIT);
    }

    public List<Item> tenders() {
        return query(
                "SELECT reference AS k, title AS label FROM tenders WHERE visibility = ? AND status NOT IN (?, ?) ORDER BY updated_at DESC LIMIT ?",
                "/marketplace/tenders/",
                Tender.Visibility.PUBLIC.name(),
                Tender.Status.DRAFT.name(),
                Tender.Status.CANCELLED.name(),
                LIMIT);
    }

    public List<Item> properties() {
        return query(
                "SELECT p.id::varchar AS k, p.title AS label FROM properties p JOIN organizations o ON o.id = p.real_estate_company_id"
                        + " WHERE p.status = ? AND o.status = ? ORDER BY p.updated_at DESC LIMIT ?",
                "/properties/",
                Property.PropertyStatus.AVAILABLE.name(),
                Organization.OrganizationStatus.APPROVED.name(),
                LIMIT);
    }

    public List<Item> buildings() {
        return query(
                "SELECT b.id::varchar AS k, b.name AS label FROM buildings b JOIN organizations o ON o.id = b.real_estate_company_id"
                        + " WHERE o.status = ? ORDER BY b.updated_at DESC LIMIT ?",
                "/buildings/",
                Organization.OrganizationStatus.APPROVED.name(),
                LIMIT);
    }

    private List<Item> query(String sql, String prefix, Object... args) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
            return rows.stream()
                    .filter(r -> r.get("label") != null)
                    .map(r -> new Item(String.valueOf(r.get("label")), prefix + r.get("k")))
                    .toList();
        } catch (Exception e) {
            log.error("SEO list query failed ({}): {}", prefix, e.getMessage());
            return List.of();
        }
    }
}
