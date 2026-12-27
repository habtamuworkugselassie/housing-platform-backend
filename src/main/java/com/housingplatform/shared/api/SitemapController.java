package com.housingplatform.shared.api;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.property.domain.Property;
import com.housingplatform.shared.dto.SeoEntry;
import com.housingplatform.shared.dto.StaticRoute;
import com.housingplatform.shared.seo.PublicPaths;
import com.housingplatform.shared.seo.SeoCatalog;
import com.housingplatform.shared.seo.SeoPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller to serve the dynamic XML sitemap for SEO.
 *
 * <p>A sitemap must list only URLs the public, unauthenticated site will actually serve, once each,
 * in their canonical form. Listing anything else spends crawl budget on pages that answer 404,
 * render an error, or duplicate a page already listed, and those URLs accumulate in Search Console
 * as "Crawled - currently not indexed", which is where this was found.
 *
 * <p>The filters below therefore mirror the public visibility rules exactly: {@link
 * com.housingplatform.identity.service.OrganizationPublicVisibility} (APPROVED only), and the
 * AVAILABLE-only rule that PropertyServiceImpl applies to public property search. Statuses are
 * bound from the enums rather than written as literals — an earlier version of this query tested
 * {@code status != 'SUSPENDED'}, a value that does not exist in PropertyStatus or BuildingStatus at
 * all, so it matched every row and the mistake was invisible.
 *
 * <p>Every URL carries a {@code <lastmod>}, which is the one hint in the sitemap format Google
 * still acts on — it uses it to decide what to recrawl. {@code changefreq} and {@code priority} are
 * kept for the crawlers that read them, but Google states plainly that it ignores both, so nothing
 * here relies on them. lastmod is only ever emitted from a real {@code updated_at}: a fabricated or
 * always-today value is worse than none, because a sitemap caught claiming everything changed today
 * gets its dates discounted wholesale.
 */
@RestController
@Tag(name = "Sitemap", description = "Sitemap generation endpoint")
public class SitemapController {

    private static final Logger log = LoggerFactory.getLogger(SitemapController.class);

    private final JdbcTemplate jdbcTemplate;
    private final com.housingplatform.shared.seo.SeoService seoService;
    private static final String BASE_URL = "https://ethiobuildconnect.et";

    public SitemapController(
            JdbcTemplate jdbcTemplate, com.housingplatform.shared.seo.SeoService seoService) {
        this.jdbcTemplate = jdbcTemplate;
        this.seoService = seoService;
    }

    /** URL prefix Amharic is served under. Mirrors src/i18n/localeRoutes.js in the frontend. */
    private static final String AMHARIC_PREFIX = "/am";

    // Sample/demo rows (seeded by "Add sample data") are excluded everywhere here: their detail
    // pages must stay out of the sitemap, and a sample row must not set an index page's lastmod.
    // Only organizations and tenders carry a sample flag; properties, buildings and listings are
    // sample when their owning organization is, so they are filtered through that join.
    private static final String NEWEST_PUBLIC_PROPERTY =
            "SELECT max(p.updated_at) FROM properties p"
                    + " JOIN organizations o ON o.id = p.real_estate_company_id"
                    + " WHERE p.status = ? AND o.status = ? AND o.sample = false";

    private static final String NEWEST_PUBLIC_BUILDING =
            "SELECT max(b.updated_at) FROM buildings b"
                    + " JOIN organizations o ON o.id = b.real_estate_company_id"
                    + " WHERE o.status = ? AND o.sample = false";

    private static final String NEWEST_PUBLIC_ORGANIZATION =
            "SELECT max(updated_at) FROM organizations WHERE status = ? AND sample = false";

    private static final String NEWEST_PUBLIC_LISTING =
            "SELECT max(l.updated_at) FROM market_listings l"
                    + " JOIN organizations o ON o.id = l.organization_id"
                    + " WHERE l.status = ? AND o.sample = false";

    private static final String NEWEST_PUBLIC_TENDER =
            "SELECT max(updated_at) FROM tenders"
                    + " WHERE visibility = ? AND status NOT IN (?, ?) AND sample = false";

    /**
     * The static URLs, given the three high-water marks the index pages share.
     *
     * <p>Passed in rather than queried per route: eleven URLs draw on three {@code max(updated_at)}
     * values between them, so the alternative is eight redundant round trips per sitemap fetch.
     */
    private List<StaticRoute> staticRoutes(
            String newestProperty,
            String newestBuilding,
            String newestOrganization,
            String newestListing,
            String newestTender) {
        List<StaticRoute> routes = new java.util.ArrayList<>();
        // The expo landing page. Its copy is frontend-side, but the page also renders the
        // newest public listings, so the listings' own high-water mark is a truthful lastmod.
        routes.add(new StaticRoute("/", "daily", "1.0", newestProperty, true));
        // Every fixed page the SEO catalogue describes. The catalogue is what the crawler pages are
        // built from, so the sitemap can only list a page that has metadata, and an Amharic edition
        // is
        // listed only where Amharic text exists: a URL here is a claim that a translation is
        // published.
        for (Map.Entry<String, SeoEntry> e : SeoCatalog.all().entrySet()) {
            String key = e.getKey();
            // A page that asks not to be indexed (a list with nothing on it yet) is not listed.
            if (!seoService.resolve("/" + key).map(SeoPage::isIndexable).orElse(true)) continue;
            String lastmod =
                    key.startsWith("directory")
                            ? newestOrganization
                            : key.equals("marketplace/tenders")
                                    ? newestTender
                                    : key.equals("marketplace/properties")
                                            ? max(newestProperty, newestBuilding)
                                            : key.startsWith("marketplace/")
                                                    ? newestListing
                                                    : key.equals("register-visitor")
                                                            ? null
                                                            : newestProperty;
            boolean major =
                    key.equals("directory/developers")
                            || key.equals("directory/contractors")
                            || key.startsWith("marketplace/");
            String freq =
                    key.startsWith("directory")
                            ? "weekly"
                            : key.equals("register-visitor") ? "monthly" : "daily";
            String priority = major ? "0.8" : key.equals("directory/media") ? "0.6" : "0.7";
            routes.add(
                    new StaticRoute("/" + key, freq, priority, lastmod, e.getValue().hasAmharic()));
        }
        // Long-form editorial; it changes when someone edits the frontend, not when a row moves.
        routes.add(new StaticRoute("/ethiopia-real-estate-market", "monthly", "0.8", null, false));
        return routes;
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    @Operation(summary = "Get Sitemap", description = "Returns the dynamic XML sitemap")
    public String getSitemap() {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append(
                "<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\""
                        + " xmlns:xhtml=\"http://www.w3.org/1999/xhtml\">\n");

        Object[] propertyArgs = {
            Property.PropertyStatus.AVAILABLE.name(),
            Organization.OrganizationStatus.APPROVED.name()
        };
        Object[] approvedOrgArgs = {Organization.OrganizationStatus.APPROVED.name()};
        Object[] listingArgs = {MarketListing.Status.PUBLISHED.name()};
        Object[] tenderArgs = {
            Tender.Visibility.PUBLIC.name(),
            Tender.Status.DRAFT.name(),
            Tender.Status.CANCELLED.name()
        };

        List<StaticRoute> routes =
                staticRoutes(
                        newestUpdate(NEWEST_PUBLIC_PROPERTY, "properties index", propertyArgs),
                        newestUpdate(NEWEST_PUBLIC_BUILDING, "buildings index", approvedOrgArgs),
                        newestUpdate(
                                NEWEST_PUBLIC_ORGANIZATION, "organizations index", approvedOrgArgs),
                        newestUpdate(NEWEST_PUBLIC_LISTING, "listings index", listingArgs),
                        newestUpdate(NEWEST_PUBLIC_TENDER, "tenders index", tenderArgs));
        for (StaticRoute route : routes) {
            String english = BASE_URL + route.path();
            if (!route.amharic()) {
                appendUrl(
                        xml, english, route.changefreq(), route.priority(), route.lastmod(), null);
                continue;
            }
            // hreflang has to be reciprocal: every edition lists every edition, itself included,
            // or Google ignores the set. So both entries carry the same block.
            String amharic = BASE_URL + amharicPath(route.path());
            String alternates = alternateLinks(english, amharic);
            appendUrl(
                    xml,
                    english,
                    route.changefreq(),
                    route.priority(),
                    route.lastmod(),
                    alternates);
            appendUrl(
                    xml,
                    amharic,
                    route.changefreq(),
                    route.priority(),
                    route.lastmod(),
                    alternates);
        }

        // Properties: public search serves AVAILABLE only, and hides those whose owning
        // organization is not APPROVED. real_estate_company_id is NOT NULL with a foreign key,
        // so there is no orphan case to allow for here — the service's `org == null ||` guards a
        // missing entry in a lookup map, not a property without a company.
        appendRows(
                xml,
                "/marketplace/properties/",
                "weekly",
                "0.8",
                "properties",
                "SELECT p.id::varchar AS id, p.updated_at AS updated_at FROM properties p"
                        + " JOIN organizations o ON o.id = p.real_estate_company_id"
                        + " WHERE p.status = ? AND o.status = ? AND o.sample = false",
                propertyArgs);

        // Buildings: every BuildingStatus is legitimately public (a PLANNED development is a
        // real page), so the only gate is the owning organization.
        appendRows(
                xml,
                "/marketplace/buildings/",
                "weekly",
                "0.8",
                "buildings",
                "SELECT b.id::varchar AS id, b.updated_at AS updated_at FROM buildings b"
                        + " JOIN organizations o ON o.id = b.real_estate_company_id"
                        + " WHERE o.status = ? AND o.sample = false",
                approvedOrgArgs);

        // Organizations: APPROVED only. PENDING_APPROVAL, REJECTED and SPONSORSHIP_PENDING are
        // all hidden from the public API, so their URLs must not be advertised.
        // Their pages are under the directory: /directory/<category>/<slug>.
        appendRows(
                xml,
                "",
                "weekly",
                "0.7",
                "organizations",
                "SELECT id, slug, type, updated_at AS updated_at FROM organizations WHERE status = ?"
                        + " AND sample = false",
                approvedOrgArgs);

        // Marketplace listings: PUBLISHED only; the public detail route is
        // /marketplace/listings/{slug}.
        appendRows(
                xml,
                "/marketplace/listings/",
                "weekly",
                "0.7",
                "listings",
                "SELECT l.slug AS id, l.updated_at AS updated_at FROM market_listings l"
                        + " JOIN organizations o ON o.id = l.organization_id"
                        + " WHERE l.status = ? AND o.status = ? AND o.sample = false",
                new Object[] {
                    MarketListing.Status.PUBLISHED.name(),
                    Organization.OrganizationStatus.APPROVED.name()
                });

        // Tenders: public and past DRAFT, never CANCELLED; the detail route is keyed by reference.
        appendRows(
                xml,
                "/marketplace/tenders/",
                "weekly",
                "0.7",
                "tenders",
                "SELECT t.reference AS id, t.updated_at AS updated_at FROM tenders t"
                        + " WHERE t.visibility = ? AND t.status NOT IN (?, ?) AND t.sample = false",
                tenderArgs);

        xml.append("</urlset>");
        return xml.toString();
    }

    /**
     * The newest {@code updated_at} among the rows an index page lists, as {@code YYYY-MM-DD}.
     *
     * <p>Returns null on an empty table or a failure, which omits the tag rather than substituting
     * today's date.
     */
    private String newestUpdate(String sql, String label, Object... args) {
        try {
            LocalDateTime newest = jdbcTemplate.queryForObject(sql, LocalDateTime.class, args);
            return newest == null ? null : newest.toLocalDate().toString();
        } catch (Exception e) {
            log.error("Sitemap: failed to read lastmod for {}; omitting the tag", label, e);
            return null;
        }
    }

    /**
     * Runs one query and appends a URL per row, using each row's own {@code updated_at} as lastmod.
     *
     * <p>A failure here is logged rather than swallowed. An earlier version caught Exception and
     * did nothing, so a broken query silently produced a sitemap missing an entire section with no
     * signal anywhere. The remaining sections are still served — a partial sitemap is more useful
     * to a crawler than a 500.
     */
    private void appendRows(
            StringBuilder xml,
            String pathPrefix,
            String freq,
            String priority,
            String label,
            String sql,
            Object... args) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, args);
            for (Map<String, Object> row : rows) {
                String path =
                        row.containsKey("slug")
                                ? PublicPaths.company(row)
                                : pathPrefix + row.get("id");
                appendUrl(xml, BASE_URL + path, freq, priority, toIsoDate(row.get("updated_at")));
            }
        } catch (Exception e) {
            log.error("Sitemap: failed to list {}; omitting that section", label, e);
        }
    }

    private static String max(String a, String b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.compareTo(b) >= 0 ? a : b;
    }

    /** Renders a timestamp column as {@code YYYY-MM-DD}, or null for anything unexpected. */
    private String toIsoDate(Object value) {
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toLocalDate().toString();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.toLocalDate().toString();
        }
        if (value instanceof LocalDate date) {
            return date.toString();
        }
        return null;
    }

    /** {@code /real-estate} in Amharic is {@code /am/real-estate}; the home page is {@code /am}. */
    private String amharicPath(String path) {
        return "/".equals(path) ? AMHARIC_PREFIX : AMHARIC_PREFIX + path;
    }

    /**
     * The reciprocal hreflang block shared by both editions of a page.
     *
     * <p>{@code x-default} names the English URL, which is what an unprefixed path serves.
     */
    private String alternateLinks(String english, String amharic) {
        return xhtmlLink("en", english)
                + xhtmlLink("am", amharic)
                + xhtmlLink("x-default", english);
    }

    private String xhtmlLink(String hreflang, String href) {
        return "    <xhtml:link rel=\"alternate\" hreflang=\""
                + hreflang
                + "\" href=\""
                + href
                + "\"/>\n";
    }

    private void appendUrl(
            StringBuilder xml, String loc, String freq, String priority, String lastmod) {
        appendUrl(xml, loc, freq, priority, lastmod, null);
    }

    private void appendUrl(
            StringBuilder xml,
            String loc,
            String freq,
            String priority,
            String lastmod,
            String alternates) {
        xml.append("  <url>\n");
        xml.append("    <loc>").append(loc).append("</loc>\n");
        if (alternates != null) {
            xml.append(alternates);
        }
        if (lastmod != null) {
            xml.append("    <lastmod>").append(lastmod).append("</lastmod>\n");
        }
        xml.append("    <changefreq>").append(freq).append("</changefreq>\n");
        xml.append("    <priority>").append(priority).append("</priority>\n");
        xml.append("  </url>\n");
    }
}
