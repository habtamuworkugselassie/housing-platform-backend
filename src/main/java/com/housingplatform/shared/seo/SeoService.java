package com.housingplatform.shared.seo;

import java.util.Optional;

/**
 * Builds the {@link SeoPage} for any public URL: fixed pages from {@link SeoCatalog}, record pages
 * (products and services, tenders, properties, buildings, organizations) from the database, so a
 * new record has correct metadata the moment it is published. One place decides title, description,
 * canonical, alternates and robots; the renderer, and later the sitemap, read from it.
 */
public interface SeoService {

    String BASE_URL = "https://ethiobuildconnect.et";

    /**
     * The page for a request path such as {@code /am/directory/banks}; empty when the path is not
     * one we describe.
     */
    Optional<SeoPage> resolve(String rawPath);
}
