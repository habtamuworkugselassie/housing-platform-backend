package com.housingplatform.property.service;

import com.housingplatform.property.dto.MarketStatisticsResponse;

/**
 * Market statistics computed from the platform's own live listings.
 *
 * <p>Written for a public page that has to compete with sites publishing figures. The advantage
 * here is not analysis, it is provenance: these numbers come from listings this platform holds, so
 * they are current, checkable against the listings themselves, and impossible for an outside
 * aggregator to reproduce.
 *
 * <p>That advantage only survives if the numbers are honest, so the rules below are deliberate and
 * should not be relaxed for a fuller-looking page:
 *
 * <ul>
 *   <li><b>Same visibility as the public site.</b> AVAILABLE listings belonging to APPROVED
 *       organizations — the rule {@code PropertyServiceImpl} applies to public search and {@code
 *       SitemapController} to the sitemap. Statistics that counted withdrawn listings or unapproved
 *       companies would describe a market no visitor can see.
 *   <li><b>Sale and rental are never pooled.</b> A median across a 24,000,000 ETB sale and a 30,000
 *       ETB monthly rent is a meaningless number that looks like a real one.
 *   <li><b>Medians, not means.</b> Property prices are right-skewed; a few high-end villas drag a
 *       mean to where no listing actually sits.
 *   <li><b>Thin buckets report nothing.</b> Below {@link #MINIMUM_SAMPLE_SIZE} priced listings the
 *       price comes back null and the page says so instead of printing a number.
 *   <li><b>Zero and missing values are excluded, not treated as zero.</b> A listing with no price
 *       is unpriced, and counting it as free would understate every median it touches.
 * </ul>
 */
public interface MarketStatisticsService {

    /**
     * Fewest priced listings a bucket needs before its median is published.
     *
     * <p>Five is a judgement, not a theorem: low enough that a young marketplace still has
     * something to show, high enough that one unusual asking price cannot become "the median price
     * in Bole".
     */
    int MINIMUM_SAMPLE_SIZE = 5;

    MarketStatisticsResponse getMarketStatistics();
}
