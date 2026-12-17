package com.housingplatform.shared.seo;

import com.housingplatform.shared.dto.SeoLink;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;

/**
 * Everything a search engine needs to understand one public URL without running JavaScript. Built
 * by {@link SeoService}, written out by {@link SeoHtmlRenderer}.
 */
@Value
@Builder
public class SeoPage {
    /** 200, or 404/410 when the record behind the URL does not exist. */
    @Builder.Default int status = 200;

    /** Where the page moved, for a 301 (absolute URL); null for a page that is here. */
    String redirect;

    /** "en" or "am". */
    @Builder.Default String locale = "en";

    String title;
    String description;

    /** Absolute canonical URL. */
    String canonical;

    /** False for a page that must stay out of the index. */
    @Builder.Default boolean indexable = true;

    /** hreflang to absolute URL; empty when the page has no twin. */
    @Builder.Default Map<String, String> alternates = Map.of();

    String heading;

    /** Paragraph of body text; plain text, escaped by the renderer. */
    String intro;

    /** Short "label: value" facts shown as a list. */
    @Builder.Default List<String> facts = List.of();

    /** Crawlable links to the next level (label, absolute URL). */
    @Builder.Default List<SeoLink> links = List.of();

    String imageUrl;

    /** Ready-made JSON-LD objects (serialised JSON), one script tag each. */
    @Builder.Default List<String> jsonLd = List.of();
}
