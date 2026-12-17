package com.housingplatform.shared.seo;

import com.housingplatform.identity.domain.Organization.OrganizationType;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The public addresses of records, in one place. Companies are under the directory, by the category
 * their type belongs to and their name ({@code /directory/developers/merit-properties-plc});
 * properties and buildings are on the marketplace ({@code /marketplace/properties/{id}}). The old
 * addresses ({@code /organizations/{id}}, {@code /properties/{id}}, {@code /buildings/{id}}, {@code
 * /real-estate}) redirect permanently to these.
 */
public final class PublicPaths {

    private PublicPaths() {}

    /** Directory category (the URL segment) and the company types it lists. */
    public static final Map<String, List<OrganizationType>> DIRECTORY = new LinkedHashMap<>();

    static {
        DIRECTORY.put(
                "developers",
                List.of(OrganizationType.REAL_ESTATE_COMPANY, OrganizationType.DEVELOPER));
        DIRECTORY.put("banks", List.of(OrganizationType.BANK));
        DIRECTORY.put("insurance", List.of(OrganizationType.INSURANCE));
        DIRECTORY.put("contractors", List.of(OrganizationType.CONTRACTOR));
        DIRECTORY.put("consultants-and-architects", List.of(OrganizationType.CONSULTANT_ARCHITECT));
        DIRECTORY.put("suppliers", List.of(OrganizationType.SUPPLIER));
        DIRECTORY.put("finishing-work", List.of(OrganizationType.FINISHING_CONTRACTOR));
        DIRECTORY.put("media", List.of(OrganizationType.MEDIA_COMPANY));
    }

    /** The directory category a company of this type is listed under. */
    public static String category(OrganizationType type) {
        if (type != null)
            for (Map.Entry<String, List<OrganizationType>> e : DIRECTORY.entrySet())
                if (e.getValue().contains(type)) return e.getKey();
        return "developers";
    }

    /** A company's page; its old address when it has no slug yet. */
    public static String company(OrganizationType type, String slug, UUID id) {
        if (slug == null || slug.isBlank()) return "/organizations/" + id;
        return "/directory/" + category(type) + "/" + slug;
    }

    /** A company's page from a database row with its {@code id}, {@code slug} and {@code type}. */
    public static String company(Map<String, Object> row) {
        Object t = row.get("type");
        OrganizationType type = null;
        try {
            if (t != null) type = OrganizationType.valueOf(String.valueOf(t));
        } catch (IllegalArgumentException ignored) {
            // a type name no longer in use: the default category
        }
        Object slug = row.get("slug");
        return company(
                type,
                slug == null ? null : String.valueOf(slug),
                UUID.fromString(String.valueOf(row.get("id"))));
    }

    public static String property(UUID id) {
        return "/marketplace/properties/" + id;
    }

    public static String building(UUID id) {
        return "/marketplace/buildings/" + id;
    }

    public static final String PROPERTIES = "/marketplace/properties";

    /**
     * The URL name of a company: lower case latin letters and digits joined by hyphens, at most 80
     * characters; "company" when the name has none (a name written only in Ethiopic). Migration
     * V115 does the same in SQL for the companies that existed before.
     */
    public static String slugify(String name) {
        String s =
                name == null
                        ? ""
                        : Normalizer.normalize(name, Normalizer.Form.NFKD)
                                .replaceAll("\\p{M}", "")
                                .toLowerCase(Locale.ROOT)
                                .replaceAll("[^a-z0-9]+", "-")
                                .replaceAll("^-+|-+$", "");
        if (s.length() > 80) s = s.substring(0, 80).replaceAll("-+$", "");
        return s.isEmpty() ? "company" : s;
    }
}
