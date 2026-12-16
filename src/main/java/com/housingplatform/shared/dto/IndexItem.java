package com.housingplatform.shared.dto;

/**
 * A record a public list page links to. {@code summary} is one line about it in English (city, what
 * it does), or null.
 */
public record IndexItem(String label, String path, String summary) {
    public IndexItem(String label, String path) {
        this(label, path, null);
    }
}
