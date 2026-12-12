package com.housingplatform.shared.dto;

public record SeoEntry(String titleEn, String descriptionEn, String titleAm, String descriptionAm) {
    public boolean hasAmharic() {
        return titleAm != null && descriptionAm != null;
    }
}
