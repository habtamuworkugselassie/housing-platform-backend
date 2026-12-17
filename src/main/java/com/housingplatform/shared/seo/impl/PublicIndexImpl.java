package com.housingplatform.shared.seo.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.property.domain.Property;
import com.housingplatform.shared.dto.IndexItem;
import com.housingplatform.shared.seo.PublicIndex;
import com.housingplatform.shared.seo.PublicPaths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** See {@link PublicIndex}. */
@Component
@RequiredArgsConstructor
public class PublicIndexImpl implements PublicIndex {

    static final int LIMIT = 48;
    private static final Logger log = LoggerFactory.getLogger(PublicIndexImpl.class);

    private final JdbcTemplate jdbc;

    @Override
    public List<IndexItem> organizations(Collection<Organization.OrganizationType> types) {
        String in = types.stream().map(t -> "?").collect(Collectors.joining(","));
        Object[] args = new Object[types.size() + 2];
        args[0] = Organization.OrganizationStatus.APPROVED.name();
        int i = 1;
        for (Organization.OrganizationType t : types) args[i++] = t.name();
        args[i] = LIMIT;
        try {
            List<Map<String, Object>> rows =
                    jdbc.queryForList(
                            "SELECT id, slug, name AS label, type, city, description,"
                                    + " business_registration, license, vat_registration, tin_registration,"
                                    + " business_registration_number, license_number, vat_number, tin_number"
                                    + " FROM organizations WHERE status = ? AND type IN ("
                                    + in
                                    + ") ORDER BY updated_at DESC LIMIT ?",
                            args);
            return rows.stream()
                    .filter(r -> r.get("label") != null)
                    .map(
                            r ->
                                    new IndexItem(
                                            String.valueOf(r.get("label")),
                                            PublicPaths.company(r),
                                            companySummary(r)))
                    .toList();
        } catch (Exception e) {
            log.error("SEO list query failed (/organizations/): {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<IndexItem> ofCompany(UUID organizationId) {
        List<IndexItem> out =
                new ArrayList<>(
                        query(
                                "SELECT id::varchar AS k, title AS label FROM properties WHERE real_estate_company_id = ? AND status = ?"
                                        + " ORDER BY updated_at DESC LIMIT ?",
                                "/marketplace/properties/",
                                organizationId,
                                Property.PropertyStatus.AVAILABLE.name(),
                                LIMIT));
        out.addAll(
                query(
                        "SELECT id::varchar AS k, name AS label FROM buildings WHERE real_estate_company_id = ?"
                                + " ORDER BY updated_at DESC LIMIT ?",
                        "/marketplace/buildings/",
                        organizationId,
                        LIMIT));
        out.addAll(
                query(
                        "SELECT slug AS k, title AS label FROM market_listings WHERE organization_id = ? AND status = ?"
                                + " ORDER BY updated_at DESC LIMIT ?",
                        "/marketplace/listings/",
                        organizationId,
                        MarketListing.Status.PUBLISHED.name(),
                        LIMIT));
        return out;
    }

    private static final String[] DOCUMENTS = {
        "business_registration",
        "license",
        "vat_registration",
        "tin_registration",
        "business_registration_number",
        "license_number",
        "vat_number",
        "tin_number"
    };

    /**
     * One line about a company for the list page: what it is, where, whether it is verified, and
     * the first sentence of its description. "Verified" means what the directory badge means: every
     * document and registration number is in ({@link Organization#getVerificationLevel()} FULL).
     */
    static String companySummary(Map<String, Object> r) {
        StringBuilder b = new StringBuilder(typeLabel(text(r.get("type"))));
        String city = text(r.get("city"));
        if (city != null) b.append(" in ").append(city);
        boolean verified = true;
        for (String c : DOCUMENTS) verified &= text(r.get(c)) != null;
        if (verified) b.append(" · Verified");
        String about = firstSentence(text(r.get("description")));
        if (about != null) b.append(" · ").append(about);
        return b.toString();
    }

    static String typeLabel(String type) {
        if (type == null) return "Company";
        return switch (type) {
            case "REAL_ESTATE_COMPANY" -> "Real estate company";
            case "DEVELOPER" -> "Developer";
            case "BANK" -> "Bank";
            case "INSURANCE" -> "Insurance company";
            case "SUPPLIER" -> "Supplier";
            case "CONTRACTOR" -> "Contractor";
            case "CONSULTANT_ARCHITECT" -> "Consultant and architect";
            case "FINISHING_CONTRACTOR" -> "Finishing contractor";
            case "MEDIA_COMPANY" -> "Media company";
            default -> "Company";
        };
    }

    /** The first sentence, cut at a word to at most 160 characters. */
    static String firstSentence(String s) {
        if (s == null) return null;
        String t = s.replaceAll("\\s+", " ").trim();
        int end = -1;
        for (int i = 0; i < t.length() - 1; i++) {
            char c = t.charAt(i);
            if ((c == '.' || c == '!' || c == '?' || c == '\u1362') && t.charAt(i + 1) == ' ') {
                end = i + 1;
                break;
            }
        }
        if (end > 0) t = t.substring(0, end);
        if (t.length() > 160) {
            int cut = t.lastIndexOf(' ', 157);
            t = t.substring(0, cut > 80 ? cut : 157).replaceAll("[,;:\\s]+$", "") + "…";
        }
        return t.isEmpty() ? null : t;
    }

    private static String text(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }

    @Override
    public List<IndexItem> listings(MarketCategory.Kind kind) {
        return query(
                "SELECT l.slug AS k, l.title AS label FROM market_listings l JOIN organizations o ON o.id = l.organization_id"
                        + " WHERE l.status = ? AND o.status = ? AND l.kind = ? ORDER BY l.featured DESC, l.updated_at DESC LIMIT ?",
                "/marketplace/listings/",
                MarketListing.Status.PUBLISHED.name(),
                Organization.OrganizationStatus.APPROVED.name(),
                kind.name(),
                LIMIT);
    }

    @Override
    public List<IndexItem> tenders() {
        return query(
                "SELECT reference AS k, title AS label FROM tenders WHERE visibility = ? AND status NOT IN (?, ?) ORDER BY updated_at DESC LIMIT ?",
                "/marketplace/tenders/",
                Tender.Visibility.PUBLIC.name(),
                Tender.Status.DRAFT.name(),
                Tender.Status.CANCELLED.name(),
                LIMIT);
    }

    @Override
    public List<IndexItem> properties() {
        return query(
                "SELECT p.id::varchar AS k, p.title AS label FROM properties p JOIN organizations o ON o.id = p.real_estate_company_id"
                        + " WHERE p.status = ? AND o.status = ? ORDER BY p.updated_at DESC LIMIT ?",
                "/marketplace/properties/",
                Property.PropertyStatus.AVAILABLE.name(),
                Organization.OrganizationStatus.APPROVED.name(),
                LIMIT);
    }

    @Override
    public List<IndexItem> buildings() {
        return query(
                "SELECT b.id::varchar AS k, b.name AS label FROM buildings b JOIN organizations o ON o.id = b.real_estate_company_id"
                        + " WHERE o.status = ? ORDER BY b.updated_at DESC LIMIT ?",
                "/marketplace/buildings/",
                Organization.OrganizationStatus.APPROVED.name(),
                LIMIT);
    }

    private List<IndexItem> query(String sql, String prefix, Object... args) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
            return rows.stream()
                    .filter(r -> r.get("label") != null)
                    .map(r -> new IndexItem(String.valueOf(r.get("label")), prefix + r.get("k")))
                    .toList();
        } catch (Exception e) {
            log.error("SEO list query failed ({}): {}", prefix, e.getMessage());
            return List.of();
        }
    }
}
