package com.housingplatform.property.service;

import com.housingplatform.property.domain.Property;
import com.housingplatform.property.dto.PropertyImageResponse;
import com.housingplatform.property.dto.PropertyRequest;
import com.housingplatform.property.dto.PropertyResponse;

/**
 * Property entity mapper. Implementation is in PropertyMapperImpl (no MapStruct so IDE runs work).
 */
public interface PropertyMapper {
    Property toEntity(PropertyRequest request);

    PropertyResponse toResponse(Property property);

    default PropertyResponse toResponseWithImages(Property property) {
        return withImages(property, toResponse(property));
    }

    /**
     * The same as {@link #toResponseWithImages} for each property of a list, in order. Their review
     * figures and tour flags are read for the whole list at once, not one query per property.
     */
    default java.util.List<PropertyResponse> toResponsesWithImages(
            java.util.List<Property> properties) {
        return properties.stream().map(this::toResponseWithImages).toList();
    }

    /** Adds the building and the pictures of the property to its response. */
    default PropertyResponse withImages(Property property, PropertyResponse response) {
        // Set building information
        if (property.getBuilding() != null) {
            response.setBuildingId(property.getBuilding().getId());
            response.setBuildingName(property.getBuilding().getName());
        }

        if (property.getImages() != null && !property.getImages().isEmpty()) {
            response.setImages(
                    property.getImages().stream()
                            .map(
                                    img -> {
                                        // Prefer disk URL (/api/v1/uploads/...) like organization
                                        // media; else legacy
                                        // BYTEA
                                        String imageUrl =
                                                img.getImageUrl() != null
                                                                && !img.getImageUrl().isBlank()
                                                        ? img.getImageUrl()
                                                        : img.hasFileData()
                                                                ? "/api/v1/properties/"
                                                                        + property.getId()
                                                                        + "/images/"
                                                                        + img.getId()
                                                                        + "/file"
                                                                : null;
                                        return PropertyImageResponse.builder()
                                                .id(img.getId())
                                                .imageUrl(imageUrl)
                                                .caption(img.getCaption())
                                                .displayOrder(img.getDisplayOrder())
                                                .isPrimary(img.getIsPrimary())
                                                .build();
                                    })
                            .toList());
        }
        return response;
    }

    void updateEntity(Property property, PropertyRequest request);
}
