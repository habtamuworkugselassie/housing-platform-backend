package com.housingplatform.shared.seo.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Organization.OrganizationType;
import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.market.dto.TenderDtos.TenderResponse;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.dto.BuildingResponse;
import com.housingplatform.property.dto.PropertyResponse;
import com.housingplatform.property.service.BuildingService;
import com.housingplatform.property.service.PropertyService;
import com.housingplatform.shared.dto.Breadcrumb;
import com.housingplatform.shared.dto.IndexItem;
import com.housingplatform.shared.dto.SeoEntry;
import com.housingplatform.shared.dto.SeoLink;
import com.housingplatform.shared.seo.PublicIndex;
import com.housingplatform.shared.seo.PublicPaths;
import com.housingplatform.shared.seo.SeoCatalog;
import com.housingplatform.shared.seo.SeoJsonLd;
import com.housingplatform.shared.seo.SeoPage;
import com.housingplatform.shared.seo.SeoService;
import com.housingplatform.shared.service.ExpoDates;
import com.housingplatform.shared.service.ExpoDatesService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** See {@link SeoService}. */
@Service
@RequiredArgsConstructor
public class SeoServiceImpl implements SeoService {

    private static final String DEFAULT_IMG =
            BASE_URL + "/images/branding/ethio-build-connect-marketplace-card.png";

    /** A property or building on the marketplace. */
    private static final Pattern RECORD =
            Pattern.compile("^marketplace/(properties|buildings)/([0-9a-fA-F-]{36})$");

    /** A company in the directory: {@code directory/<category>/<slug>}. */
    private static final Pattern COMPANY =
            Pattern.compile("^directory/([a-z-]+)/([a-z0-9-]{1,100})$");

    /** Addresses records had before they moved; each redirects permanently. */
    private static final Pattern OLD_RECORD =
            Pattern.compile("^(properties|buildings|organizations)/([0-9a-fA-F-]{36})$");

    private static final Pattern LISTING =
            Pattern.compile("^marketplace/listings/([A-Za-z0-9._-]+)$");
    private static final Pattern TENDER =
            Pattern.compile("^marketplace/tenders/([A-Za-z0-9._-]+)$");

    private final PropertyService properties;
    private final BuildingService buildings;
    private final OrganizationService organizations;
    private final MarketListingService listings;
    private final TenderService tenders;
    private final PublicIndex index;
    private final ExpoDatesService expoDates;

    /**
     * The page for a request path such as {@code /am/directory/banks}; empty when the path is not
     * one we describe.
     */
    @Override
    public Optional<SeoPage> resolve(String rawPath) {
        String path = normalise(rawPath);
        boolean am = path.equals("am") || path.startsWith("am/");
        String key = am ? (path.equals("am") ? "" : path.substring(3)) : path;
        String prefix = am ? "/am" : "";
        // The old real-estate lists are the marketplace's property board now.
        if (key.equals("real-estate")
                || key.equals("properties")
                || key.equals("buildings")
                || key.equals("marketplace/real-estate"))
            return Optional.of(redirect(prefix + PublicPaths.PROPERTIES));
        if (key.equals("live")) return Optional.of(live(am));
        Optional<SeoEntry> section = SeoCatalog.find(key);
        if (section.isPresent()) return Optional.of(section(key, section.get(), am));
        Matcher m;
        if ((m = LISTING.matcher(key)).matches()) return Optional.of(listing(m.group(1), am));
        if ((m = TENDER.matcher(key)).matches()) return Optional.of(tender(m.group(1), am));
        if ((m = COMPANY.matcher(key)).matches() && PublicPaths.DIRECTORY.containsKey(m.group(1)))
            return Optional.of(company(m.group(1), m.group(2), am));
        if ((m = RECORD.matcher(key)).matches()) {
            UUID id = uuid(m.group(2));
            if (id == null) return Optional.of(gone());
            return Optional.of(
                    m.group(1).equals("properties") ? property(id, am) : building(id, am));
        }
        if ((m = OLD_RECORD.matcher(key)).matches()) {
            UUID id = uuid(m.group(2));
            if (id == null) return Optional.of(gone());
            return Optional.of(
                    switch (m.group(1)) {
                        case "properties" -> redirect(prefix + PublicPaths.property(id));
                        case "buildings" -> redirect(prefix + PublicPaths.building(id));
                        default -> companyRedirect(id, prefix);
                    });
        }
        return Optional.empty();
    }

    public static String normalise(String raw) {
        String p = raw == null ? "" : raw;
        int q = p.indexOf('?');
        if (q >= 0) p = p.substring(0, q);
        p = p.replaceFirst("^/seo-proxy", "");
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    // ------------------------------------------------------------------ fixed pages

    private SeoPage section(String key, SeoEntry e, boolean am) {
        String urlPath = key.isEmpty() ? "" : "/" + key;
        Map<String, String> alternates = new LinkedHashMap<>();
        if (e.hasAmharic()) {
            alternates.put("en", BASE_URL + (urlPath.isEmpty() ? "/" : urlPath));
            alternates.put("am", BASE_URL + "/am" + urlPath);
            alternates.put("x-default", alternates.get("en"));
        }
        boolean translated = !am || e.hasAmharic();
        ExpoDates expo = expoDates.current();
        String title = expo.fill(am && e.hasAmharic() ? e.titleAm() : e.titleEn());
        String description =
                expo.fill(am && e.hasAmharic() ? e.descriptionAm() : e.descriptionEn());
        String canonicalPath = (am ? "/am" : "") + urlPath;
        String heading = title.replaceFirst(" - Ethio Build Connect.*$", "");
        String canonical = BASE_URL + canonicalPath;
        List<IndexItem> items = translated ? itemsFor(key) : List.of();
        // Summaries are in English: the Amharic edition lists the names only.
        if (am) items = items.stream().map(it -> new IndexItem(it.label(), it.path())).toList();
        // A list page with nothing on it is a heading and a sentence: Google files it as "Crawled
        // - currently not indexed". It asks not to be indexed until it lists something.
        boolean emptyList = isListPage(key) && items.isEmpty();
        List<SeoLink> links = new ArrayList<>();
        for (IndexItem it : items)
            links.add(
                    new SeoLink(
                            it.label(), BASE_URL + (am ? "/am" : "") + it.path(), it.summary()));
        links.add(new SeoLink("Ethio Build Connect", BASE_URL + (am ? "/am" : "/")));
        List<String> ld = new ArrayList<>();
        ld.add(SeoJsonLd.breadcrumbs(sectionTrail(key, heading, canonical)));
        ld.add(SeoJsonLd.collection(heading, canonical, description, items));
        return SeoPage.builder()
                .locale(am && e.hasAmharic() ? "am" : "en")
                .title(title)
                .description(description)
                .canonical(canonical)
                .indexable(translated && !emptyList)
                .alternates(translated ? alternates : Map.of())
                .heading(heading)
                .intro(description)
                .links(links)
                .imageUrl(DEFAULT_IMG)
                .jsonLd(ld)
                .build();
    }

    /**
     * The expo's live page. Handled here, not in {@link SeoCatalog}, so a crawler and a social
     * share card get the right title, description and image for {@code /live} instead of the home
     * page's — but it stays out of the sitemap and is marked noindex, because outside the expo it
     * has no live stream and an always-thin page should not be offered to search (UX-8). Social
     * scrapers read the OpenGraph tags regardless of the robots directive, so a shared /live link
     * still previews well.
     */
    private SeoPage live(boolean am) {
        ExpoDates expo = expoDates.current();
        String title =
                am
                        ? "የኢትዮ ቢልድ ኮኔክት ኤክስፖን በቀጥታ ይመልከቱ"
                        : "Watch the Ethio Build Connect Expo Live - Ethio Build Connect";
        String description =
                expo.fill(
                        am
                                ? "ከኢትዮጵያ የሪል እስቴት እና የግንባታ ኤክስፖ በቀጥታ፦ ክፍለ ጊዜዎች፣ የኤግዚቢተር ማሳያዎች እና ማስታወቂያዎች። በ{{expo_dates_am}} በአዲስ ኮንቬንሽን ማእከል ይመልከቱ።"
                                : "Live from Ethiopia's real estate and construction expo at the Addis"
                                        + " Convention Center: sessions, exhibitor stands and"
                                        + " announcements. Watch online during {{expo_dates}}.");
        String urlPath = "/live";
        String canonical = BASE_URL + (am ? "/am" : "") + urlPath;
        String heading = am ? title : title.replaceFirst(" - Ethio Build Connect.*$", "");
        Map<String, String> alternates = new LinkedHashMap<>();
        alternates.put("en", BASE_URL + urlPath);
        alternates.put("am", BASE_URL + "/am" + urlPath);
        alternates.put("x-default", alternates.get("en"));
        List<SeoLink> links = new ArrayList<>();
        links.add(new SeoLink("Ethio Build Connect", BASE_URL + (am ? "/am" : "/")));
        List<Breadcrumb> trail = new ArrayList<>();
        trail.add(new Breadcrumb("Home", BASE_URL + "/"));
        trail.add(new Breadcrumb(heading, canonical));
        return SeoPage.builder()
                .locale(am ? "am" : "en")
                .title(title)
                .description(description)
                .canonical(canonical)
                .indexable(false)
                .alternates(alternates)
                .heading(heading)
                .intro(description)
                .links(links)
                .imageUrl(DEFAULT_IMG)
                .jsonLd(List.of(SeoJsonLd.breadcrumbs(trail)))
                .build();
    }

    /** The directory's category pages, by catalogue key. */
    private static final Map<String, List<OrganizationType>> DIRECTORY = directoryKeys();

    private static Map<String, List<OrganizationType>> directoryKeys() {
        Map<String, List<OrganizationType>> m = new LinkedHashMap<>();
        PublicPaths.DIRECTORY.forEach((k, v) -> m.put("directory/" + k, v));
        return m;
    }

    /** A page whose content is a list of records (directory, marketplace boards, listings). */
    static boolean isListPage(String key) {
        return DIRECTORY.containsKey(key)
                || switch (key) {
                    case "marketplace/products",
                            "marketplace/services",
                            "marketplace/tenders",
                            "marketplace/properties" -> true;
                    default -> false;
                };
    }

    /** The records a list page shows, so a crawler can follow links to them. */
    private List<IndexItem> itemsFor(String key) {
        if (DIRECTORY.containsKey(key)) return index.organizations(DIRECTORY.get(key));
        return switch (key) {
            case "directory", "marketplace" -> SeoCatalog.all().entrySet().stream()
                    .filter(en -> en.getKey().startsWith(key + "/"))
                    .map(
                            en ->
                                    new IndexItem(
                                            en.getValue()
                                                    .titleEn()
                                                    .replaceFirst(" - Ethio Build Connect.*$", ""),
                                            "/" + en.getKey()))
                    .toList();
            case "marketplace/products" -> index.listings(MarketCategory.Kind.PRODUCT);
            case "marketplace/services" -> index.listings(MarketCategory.Kind.SERVICE);
            case "marketplace/tenders" -> index.tenders();
            case "marketplace/properties" -> concat(index.properties(), index.buildings());
            default -> List.of();
        };
    }

    private static List<Breadcrumb> sectionTrail(String key, String heading, String canonical) {
        List<Breadcrumb> t = new ArrayList<>();
        t.add(new Breadcrumb("Home", BASE_URL + "/"));
        if (key.startsWith("directory/"))
            t.add(new Breadcrumb("Directory", BASE_URL + "/directory"));
        else if (key.startsWith("marketplace/"))
            t.add(new Breadcrumb("Marketplace", BASE_URL + "/marketplace"));
        t.add(new Breadcrumb(heading, canonical));
        return t;
    }

    // ------------------------------------------------------------------ records

    private SeoPage listing(String slug, boolean am) {
        try {
            ListingResponse l = listings.seoDetail(slug);
            String desc =
                    notBlank(l.getDescriptionEn())
                            ? l.getDescriptionEn()
                            : l.getTitle() + " on Ethio Build Connect.";
            List<String> facts = new ArrayList<>();
            if (l.getCategoryNameEn() != null) facts.add("Category: " + l.getCategoryNameEn());
            if (l.getSeller() != null && l.getSeller().getName() != null)
                facts.add("Seller: " + l.getSeller().getName());
            if (l.getUnitPrice() != null) {
                facts.add(
                        "Price: "
                                + l.getUnitPrice().stripTrailingZeros().toPlainString()
                                + " "
                                + l.getCurrency()
                                + (l.getUnit() != null ? " per " + l.getUnit() : "")
                                + (l.isVatInclusive() ? " (VAT included)" : " (excluding VAT)"));
            } else if (l.getPriceFrom() != null) {
                facts.add(
                        "Price from "
                                + l.getPriceFrom().stripTrailingZeros().toPlainString()
                                + " "
                                + l.getCurrency()
                                + (l.getUnit() != null ? " per " + l.getUnit() : ""));
            }
            if (l.getDeliveryAreas() != null && !l.getDeliveryAreas().isEmpty())
                facts.add("Delivers to: " + String.join(", ", l.getDeliveryAreas()));
            if (l.getServiceArea() != null) facts.add("Service area: " + l.getServiceArea());
            if (l.getLeadTimeDays() != null)
                facts.add("Lead time: " + l.getLeadTimeDays() + " days");
            if (l.getKind() != MarketCategory.Kind.SERVICE && l.getDeliveryFee() != null) {
                facts.add(
                        l.getDeliveryFee().signum() == 0
                                ? "Delivery: free"
                                : "Delivery fee: "
                                        + l.getDeliveryFee().stripTrailingZeros().toPlainString()
                                        + " "
                                        + l.getCurrency());
            }
            if (l.getKind() != MarketCategory.Kind.SERVICE && l.getDeliveryDays() != null)
                facts.add("Delivery time: up to " + l.getDeliveryDays() + " days after dispatch");
            if (l.getKind() != MarketCategory.Kind.SERVICE && l.getReturnPolicy() != null) {
                var rp = l.getReturnPolicy();
                facts.add(
                        rp.getType() == Organization.ReturnPolicy.FINITE_WINDOW
                                        && rp.getWindowDays() != null
                                ? "Returns: accepted within "
                                        + rp.getWindowDays()
                                        + " days"
                                        + (rp.getFees()
                                                        == com.housingplatform.identity.domain
                                                                .Organization.ReturnFees.FREE
                                                ? " (free return)"
                                                : " (buyer pays return shipping)")
                                : "Returns: not accepted");
            }
            String image =
                    l.getImages() != null && !l.getImages().isEmpty()
                            ? absolute(l.getImages().get(0).getImageUrl())
                            : null;
            String url = BASE_URL + "/marketplace/listings/" + slug;
            List<String> images = new ArrayList<>();
            if (l.getImages() != null)
                for (var im : l.getImages()) {
                    String a = absolute(im.getImageUrl());
                    if (a != null) images.add(a);
                }
            boolean svc = l.getKind() == MarketCategory.Kind.SERVICE;
            List<String> ld =
                    new ArrayList<>(
                            breadcrumb(
                                    svc ? "Services" : "Products",
                                    svc ? "/marketplace/services" : "/marketplace/products",
                                    l.getTitle(),
                                    url));
            String product = SeoJsonLd.listing(l, url, desc, images);
            if (product != null) ld.add(product);
            SeoPage page =
                    recordPage(
                            "marketplace/listings/" + slug,
                            l.getTitle() + " | Ethio Build Connect",
                            desc,
                            l.getTitle(),
                            facts,
                            image,
                            am,
                            ld);
            return l.isSample() ? withIndexable(page, false) : page;
        } catch (Exception e) {
            return gone();
        }
    }

    private SeoPage tender(String reference, boolean am) {
        try {
            TenderResponse t = tenders.seoDetail(reference);
            String desc = notBlank(t.getScopeEn()) ? t.getScopeEn() : t.getTitle();
            List<String> facts = new ArrayList<>();
            facts.add("Reference: " + t.getReference());
            if (t.getCategoryNameEn() != null) facts.add("Category: " + t.getCategoryNameEn());
            if (t.getSiteLocation() != null) facts.add("Site: " + t.getSiteLocation());
            if (t.getDeveloper() != null && t.getDeveloper().getName() != null)
                facts.add("Developer: " + t.getDeveloper().getName());
            if (t.isBudgetVisible() && t.getBudgetMin() != null && t.getBudgetMax() != null) {
                facts.add(
                        "Budget: "
                                + t.getBudgetMin().toPlainString()
                                + " to "
                                + t.getBudgetMax().toPlainString()
                                + " "
                                + t.getCurrency());
            }
            SeoPage page =
                    recordPage(
                            "marketplace/tenders/" + reference,
                            t.getTitle() + " | Ethio Build Connect Tenders",
                            desc,
                            t.getTitle(),
                            facts,
                            null,
                            am,
                            breadcrumb(
                                    "Tenders",
                                    "/marketplace/tenders",
                                    t.getTitle(),
                                    BASE_URL + "/marketplace/tenders/" + reference));
            return t.isSample() ? withIndexable(page, false) : page;
        } catch (Exception e) {
            return gone();
        }
    }

    private SeoPage property(UUID id, boolean am) {
        try {
            PropertyResponse p = properties.getPropertyById(id);
            String title = notBlank(p.getTitle()) ? p.getTitle() : "Property in Ethiopia";
            String desc =
                    notBlank(p.getDescription())
                            ? p.getDescription()
                            : "View details on Ethio Build Connect.";
            List<String> facts = new ArrayList<>();
            if (p.getType() != null) facts.add("Type: " + p.getType());
            if (p.getCity() != null) facts.add("Location: " + p.getCity());
            if (p.getBedrooms() != null) facts.add("Bedrooms: " + p.getBedrooms());
            if (p.getBathrooms() != null) facts.add("Bathrooms: " + p.getBathrooms());
            if (p.getArea() != null) facts.add("Area: " + p.getArea() + " m2");
            if (p.getPriceETB() != null)
                facts.add(
                        "Price: " + p.getPriceETB().stripTrailingZeros().toPlainString() + " ETB");
            if (p.getRealEstateCompanyName() != null)
                facts.add("Listed by: " + p.getRealEstateCompanyName());
            String image =
                    p.getImages() != null
                                    && !p.getImages().isEmpty()
                                    && p.getImages().get(0) != null
                            ? absolute(p.getImages().get(0).getImageUrl())
                            : null;
            String url = BASE_URL + PublicPaths.property(id);
            List<String> ld =
                    new ArrayList<>(breadcrumb("Properties", PublicPaths.PROPERTIES, title, url));
            ld.add(SeoJsonLd.property(p, url, desc, image));
            SeoPage page =
                    recordPage(
                            PublicPaths.property(id).substring(1),
                            title + " | Ethio Build Connect",
                            desc,
                            title,
                            facts,
                            image,
                            am,
                            ld);
            // Only a property that is on the market, and not demo data, belongs in search results.
            return p.getStatus() == Property.PropertyStatus.AVAILABLE
                            && !p.isRealEstateCompanySample()
                    ? page
                    : withIndexable(page, false);
        } catch (Exception e) {
            return gone();
        }
    }

    private SeoPage building(UUID id, boolean am) {
        try {
            BuildingResponse b = buildings.getBuildingById(id);
            String title = notBlank(b.getName()) ? b.getName() : "Building in Ethiopia";
            String desc =
                    notBlank(b.getDescription())
                            ? b.getDescription()
                            : "Building details on Ethio Build Connect.";
            List<String> facts = new ArrayList<>();
            if (b.getCity() != null) facts.add("Location: " + b.getCity());
            if (b.getTotalFloors() != null) facts.add("Floors: " + b.getTotalFloors());
            if (b.getTotalUnits() != null) facts.add("Units: " + b.getTotalUnits());
            SeoPage page =
                    recordPage(
                            PublicPaths.building(id).substring(1),
                            title + " | Ethio Build Connect",
                            desc,
                            title,
                            facts,
                            null,
                            am,
                            breadcrumb(
                                    "Properties",
                                    PublicPaths.PROPERTIES,
                                    title,
                                    BASE_URL + PublicPaths.building(id)));
            return b.isRealEstateCompanySample() ? withIndexable(page, false) : page;
        } catch (Exception e) {
            return gone();
        }
    }

    /** A company's page, found by the name in its address. */
    private SeoPage company(String category, String slug, boolean am) {
        OrganizationResponse o;
        try {
            o = organizations.getOrganizationBySlug(slug);
        } catch (Exception e) {
            return gone();
        }
        String path = PublicPaths.company(o.getType(), o.getSlug(), o.getId());
        // Listed under another category (its type changed): send it to where it is now.
        if (!path.equals("/directory/" + category + "/" + slug))
            return redirect((am ? "/am" : "") + path);
        String title = notBlank(o.getName()) ? o.getName() : "Company in Ethiopia";
        String desc =
                notBlank(o.getDescription())
                        ? o.getDescription()
                        : title + " on the Ethio Build Connect directory.";
        List<String> facts = new ArrayList<>();
        if (o.getType() != null)
            facts.add("Type: " + o.getType().name().replace('_', ' ').toLowerCase());
        if (o.getCity() != null) facts.add("Location: " + o.getCity());
        String image = absolute(o.getLogoUrl());
        String url = BASE_URL + path;
        String categoryKey = "directory/" + PublicPaths.category(o.getType());
        String categoryName =
                SeoCatalog.find(categoryKey)
                        .map(e -> e.titleEn().replaceFirst(" - Ethio Build Connect.*$", ""))
                        .orElse("Directory");
        List<String> ld = new ArrayList<>(breadcrumb(categoryName, "/" + categoryKey, title, url));
        ld.add(SeoJsonLd.organization(o, url, image));
        SeoPage page =
                recordPage(
                        path.substring(1),
                        title + " | Ethio Build Connect",
                        desc,
                        title,
                        facts,
                        image,
                        am,
                        ld);
        // Sample/demo companies are still shown on the site (with a demo label), but must not be
        // indexed by search engines until a real partner replaces them.
        if (o.isSample()) page = withIndexable(page, false);
        // What the company offers, so a crawler reaches it from the company.
        List<SeoLink> links = new ArrayList<>();
        for (IndexItem it : index.ofCompany(o.getId()))
            links.add(new SeoLink(it.label(), BASE_URL + it.path()));
        links.addAll(page.getLinks());
        return withLinks(page, links);
    }

    /** {@code /organizations/<id>}: the company's page moved under the directory. */
    private SeoPage companyRedirect(UUID id, String prefix) {
        try {
            OrganizationResponse o = organizations.getOrganizationById(id);
            return redirect(prefix + PublicPaths.company(o.getType(), o.getSlug(), o.getId()));
        } catch (Exception e) {
            return gone();
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Record pages have one edition (English): the data is whatever the company typed, so an
     * Amharic URL points at it.
     */
    private SeoPage recordPage(
            String path,
            String title,
            String description,
            String heading,
            List<String> facts,
            String image,
            boolean am,
            List<String> jsonLd) {
        return SeoPage.builder()
                .locale("en")
                .title(title)
                .description(description)
                .canonical(BASE_URL + "/" + path)
                .heading(heading)
                .intro(description)
                .facts(facts)
                .imageUrl(image != null ? image : DEFAULT_IMG)
                .links(List.of(new SeoLink("Ethio Build Connect", BASE_URL + "/")))
                .jsonLd(jsonLd)
                .build();
    }

    private static List<String> breadcrumb(
            String sectionName, String sectionPath, String pageName, String pageUrl) {
        return List.of(
                SeoJsonLd.breadcrumbs(
                        List.of(
                                new Breadcrumb("Home", BASE_URL + "/"),
                                new Breadcrumb(sectionName, BASE_URL + sectionPath),
                                new Breadcrumb(pageName, pageUrl))));
    }

    private static SeoPage withIndexable(SeoPage p, boolean indexable) {
        return SeoPage.builder()
                .status(p.getStatus())
                .locale(p.getLocale())
                .title(p.getTitle())
                .description(p.getDescription())
                .canonical(p.getCanonical())
                .indexable(indexable)
                .alternates(p.getAlternates())
                .heading(p.getHeading())
                .intro(p.getIntro())
                .facts(p.getFacts())
                .links(p.getLinks())
                .imageUrl(p.getImageUrl())
                .jsonLd(p.getJsonLd())
                .build();
    }

    private static SeoPage redirect(String path) {
        return SeoPage.builder()
                .status(301)
                .redirect(BASE_URL + path)
                .title("Moved")
                .description("")
                .indexable(false)
                .build();
    }

    private static SeoPage withLinks(SeoPage p, List<SeoLink> links) {
        return SeoPage.builder()
                .status(p.getStatus())
                .locale(p.getLocale())
                .title(p.getTitle())
                .description(p.getDescription())
                .canonical(p.getCanonical())
                .indexable(p.isIndexable())
                .alternates(p.getAlternates())
                .heading(p.getHeading())
                .intro(p.getIntro())
                .facts(p.getFacts())
                .links(links)
                .imageUrl(p.getImageUrl())
                .jsonLd(p.getJsonLd())
                .build();
    }

    private static UUID uuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static <T> List<T> concat(List<T> a, List<T> b) {
        List<T> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static SeoPage gone() {
        return SeoPage.builder()
                .status(410)
                .title("Page not found")
                .description("This page no longer exists.")
                .indexable(false)
                .build();
    }

    private static String absolute(String url) {
        if (url == null || url.isBlank()) return null;
        return url.startsWith("http") ? url : BASE_URL + (url.startsWith("/") ? "" : "/") + url;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
