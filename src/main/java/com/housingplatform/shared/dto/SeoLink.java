package com.housingplatform.shared.dto;

/** A link on a crawler page, with an optional line of text shown under it. */
public record SeoLink(String label, String url, String summary) {
    public SeoLink(String label, String url) {
        this(label, url, null);
    }
}
