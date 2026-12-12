package com.housingplatform.shared.dto;

/**
 * A URL that is not backed by a single row.
 *
 * <p>{@code lastmod} is null for a page whose content is written in the frontend — its date lives
 * in the git history, not the database, and guessing one would be a false signal. For an index page
 * it is the newest {@code updated_at} among the rows the page lists, which is exactly when that
 * page last changed.
 *
 * <p>Deliberately absent from this list: {@code /exhibition}, which renders the same view as {@code
 * /} and now canonicalises to it; {@code /marketplace/real-estate}, which does the same against
 * {@code /real-estate}; and {@code /ethio-real-estate-marketplace.html}, four sentences of
 * duplicate copy that nginx now redirects to {@code /real-estate}. Asking Google to crawl a page in
 * order to be told it is a copy of another page wastes the request twice.
 */
/**
 * A static URL, and whether it has an Amharic edition.
 *
 * <p>{@code amharic} drives both the {@code /am} entry and the hreflang alternates. It is false for
 * pages whose Amharic route is deliberately noindex — the market guide, which is English by design
 * — because a sitemap entry and an alternate are both claims that a translation is published there.
 */
public record StaticRoute(
        String path, String changefreq, String priority, String lastmod, boolean amharic) {}
