package com.housingplatform.shared.seo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.property.dto.PropertyResponse;
import com.housingplatform.shared.dto.Breadcrumb;
import com.housingplatform.shared.dto.IndexItem;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** schema.org markup for crawler pages. Only facts we hold are emitted; nothing is invented. */
public final class SeoJsonLd {
    private static final ObjectMapper JSON = new ObjectMapper();

    private SeoJsonLd() {}

    static String write(Map<String, Object> node) {
        try {
            return JSON.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    /** A small typed object with stable key order, e.g. {"@type":"Brand","name":"..."}. */
    private static Map<String, Object> typed(String type, String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("@type", type);
        m.put(key, value);
        return m;
    }

    private static Map<String, Object> node(String type) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("@context", "https://schema.org");
        m.put("@type", type);
        return m;
    }

    /** The last crumb is the page itself and carries no URL, as Google expects. */
    public static String breadcrumbs(List<Breadcrumb> trail) {
        Map<String, Object> m = node("BreadcrumbList");
        List<Object> items = new ArrayList<>();
        for (int i = 0; i < trail.size(); i++) {
            Map<String, Object> li = new LinkedHashMap<>();
            li.put("@type", "ListItem");
            li.put("position", i + 1);
            li.put("name", trail.get(i).name());
            if (i < trail.size() - 1) li.put("item", trail.get(i).url());
            items.add(li);
        }
        m.put("itemListElement", items);
        return write(m);
    }

    public static String collection(
            String name, String url, String description, List<IndexItem> items) {
        Map<String, Object> m = node("CollectionPage");
        m.put("name", name);
        m.put("url", url);
        if (description != null) m.put("description", description);
        if (!items.isEmpty()) {
            Map<String, Object> list = new LinkedHashMap<>();
            list.put("@type", "ItemList");
            List<Object> els = new ArrayList<>();
            int i = 1;
            for (IndexItem it : items) {
                Map<String, Object> li = new LinkedHashMap<>();
                li.put("@type", "ListItem");
                li.put("position", i++);
                li.put("name", it.label());
                li.put("url", SeoService.BASE_URL + it.path());
                if (it.summary() != null) li.put("description", it.summary());
                els.add(li);
            }
            list.put("itemListElement", els);
            m.put("mainEntity", list);
        }
        return write(m);
    }

    /**
     * The Product (or Service) markup of a listing; null for a product with neither a price nor
     * reviews ("price on request"). Google requires a Product to carry offers, a review or an
     * aggregateRating, and reports every one without as an error in Product snippets.
     */
    public static String listing(
            ListingResponse l, String url, String description, List<String> images) {
        boolean service = l.getKind() != null && l.getKind().name().equals("SERVICE");
        boolean priced = l.getUnitPrice() != null || l.getPriceFrom() != null;
        boolean rated = l.getRatingAvg() != null && l.getRatingCount() > 0;
        if (!service && !priced && !rated) return null;
        Map<String, Object> m = node(service ? "Service" : "Product");
        m.put("name", l.getTitle());
        if (description != null) m.put("description", description);
        m.put("url", url);
        if (!images.isEmpty()) m.put("image", images);
        if (l.getBrand() != null && !l.getBrand().isBlank())
            m.put("brand", typed("Brand", "name", l.getBrand()));
        if (l.getSeller() != null && l.getSeller().getName() != null) {
            m.put(
                    service ? "provider" : "manufacturer",
                    typed("Organization", "name", l.getSeller().getName()));
        }
        if (service && l.getServiceArea() != null) m.put("areaServed", l.getServiceArea());
        BigDecimal price = l.getUnitPrice() != null ? l.getUnitPrice() : l.getPriceFrom();
        if (price != null) {
            Map<String, Object> offer = new LinkedHashMap<>();
            offer.put("@type", "Offer");
            offer.put("url", url);
            offer.put("price", price.stripTrailingZeros().toPlainString());
            offer.put("priceCurrency", l.getCurrency());
            offer.put(
                    "availability",
                    l.getStockQty() != null && l.getStockQty().signum() == 0 && !service
                            ? "https://schema.org/OutOfStock"
                            : "https://schema.org/InStock");
            if (l.getSeller() != null && l.getSeller().getName() != null)
                offer.put("seller", typed("Organization", "name", l.getSeller().getName()));
            if (!service) {
                Map<String, Object> returns = returnPolicy(l);
                if (returns != null) offer.put("hasMerchantReturnPolicy", returns);
                Map<String, Object> shipping = shipping(l);
                if (shipping != null) offer.put("shippingDetails", shipping);
            }
            m.put("offers", offer);
        }
        // Ratings only when real reviews exist: markup claiming ratings that are not shown is a
        // violation.
        if (l.getRatingAvg() != null && l.getRatingCount() > 0) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("@type", "AggregateRating");
            r.put("ratingValue", l.getRatingAvg().stripTrailingZeros().toPlainString());
            r.put("reviewCount", l.getRatingCount());
            m.put("aggregateRating", r);
        }
        return write(m);
    }

    /** The seller's return policy as schema.org: no returns unless the seller set a window. */
    private static Map<String, Object> returnPolicy(ListingResponse l) {
        var rp = l.getReturnPolicy();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("@type", "MerchantReturnPolicy");
        m.put("applicableCountry", "ET");
        if (rp != null
                && rp.getType() == Organization.ReturnPolicy.FINITE_WINDOW
                && rp.getWindowDays() != null) {
            m.put("returnPolicyCategory", "https://schema.org/MerchantReturnFiniteReturnWindow");
            m.put("merchantReturnDays", rp.getWindowDays());
            m.put(
                    "returnFees",
                    rp.getFees() == Organization.ReturnFees.FREE
                            ? "https://schema.org/FreeReturn"
                            : "https://schema.org/ReturnShippingFees");
        } else {
            m.put("returnPolicyCategory", "https://schema.org/MerchantReturnNotPermitted");
        }
        return m;
    }

    /**
     * Where, how fast and for how much the seller delivers. A rate and a transit time appear only
     * when the seller stated them on the listing; otherwise delivery is quoted per order and the
     * markup says nothing about it.
     */
    private static Map<String, Object> shipping(ListingResponse l) {
        boolean hasAreas = l.getDeliveryAreas() != null && !l.getDeliveryAreas().isEmpty();
        if (!hasAreas
                && l.getLeadTimeDays() == null
                && l.getDeliveryFee() == null
                && l.getDeliveryDays() == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("@type", "OfferShippingDetails");
        if (l.getDeliveryFee() != null) {
            Map<String, Object> rate =
                    typed(
                            "MonetaryAmount",
                            "value",
                            l.getDeliveryFee().signum() == 0
                                    ? "0"
                                    : l.getDeliveryFee().stripTrailingZeros().toPlainString());
            rate.put("currency", l.getCurrency());
            m.put("shippingRate", rate);
        }
        m.put("shippingDestination", typed("DefinedRegion", "addressCountry", "ET"));
        if (l.getLeadTimeDays() != null || l.getDeliveryDays() != null) {
            Map<String, Object> time = new LinkedHashMap<>();
            time.put("@type", "ShippingDeliveryTime");
            if (l.getLeadTimeDays() != null) time.put("handlingTime", days(l.getLeadTimeDays()));
            if (l.getDeliveryDays() != null) time.put("transitTime", days(l.getDeliveryDays()));
            m.put("deliveryTime", time);
        }
        return m;
    }

    private static Map<String, Object> days(int max) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("@type", "QuantitativeValue");
        q.put("minValue", 0);
        q.put("maxValue", max);
        q.put("unitCode", "DAY");
        return q;
    }

    public static String organization(OrganizationResponse o, String url, String logo) {
        Map<String, Object> m = node("Organization");
        m.put("name", o.getName());
        m.put("url", url);
        if (logo != null) m.put("logo", logo);
        if (o.getDescription() != null && !o.getDescription().isBlank())
            m.put("description", o.getDescription());
        Map<String, Object> addr = new LinkedHashMap<>();
        addr.put("@type", "PostalAddress");
        if (o.getCity() != null) addr.put("addressLocality", o.getCity());
        addr.put("addressCountry", "ET");
        m.put("address", addr);
        List<String> same = new ArrayList<>();
        for (String s :
                new String[] {
                    o.getWebsite(),
                    o.getFacebookUrl(),
                    o.getInstagramUrl(),
                    o.getLinkedinUrl(),
                    o.getTwitterUrl(),
                    o.getYoutubeUrl()
                }) {
            if (s != null && s.startsWith("http")) same.add(s);
        }
        if (!same.isEmpty()) m.put("sameAs", same);
        return write(m);
    }

    public static String property(
            PropertyResponse p, String url, String description, String image) {
        Map<String, Object> m = node("RealEstateListing");
        m.put("name", p.getTitle());
        m.put("url", url);
        if (description != null) m.put("description", description);
        if (image != null) m.put("image", image);
        // ETB 1 is how the platform stores "price on request": not a price to publish.
        if (p.getPriceETB() != null && p.getPriceETB().compareTo(java.math.BigDecimal.ONE) > 0) {
            Map<String, Object> offer =
                    typed("Offer", "price", p.getPriceETB().stripTrailingZeros().toPlainString());
            offer.put("priceCurrency", "ETB");
            m.put("offers", offer);
        }
        Map<String, Object> addr = new LinkedHashMap<>();
        addr.put("@type", "PostalAddress");
        if (p.getCity() != null) addr.put("addressLocality", p.getCity());
        addr.put("addressCountry", "ET");
        m.put("contentLocation", addr);
        return write(m);
    }
}
