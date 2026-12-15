package com.housingplatform.property.dto;

import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A property's 360-degree virtual tour: an external tour link, uploaded scenes, or both. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PropertyTourResponse {

    /** An https link from a known 360-degree host, shown in an iframe; null when there is none. */
    private String externalUrl;

    /** The uploaded panoramas, in order. Never null. */
    private List<Scene> scenes;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Scene {
        private UUID id;
        private String title;
        private String imageUrl;
        private int sortOrder;
        private Double initialYaw;
    }
}
