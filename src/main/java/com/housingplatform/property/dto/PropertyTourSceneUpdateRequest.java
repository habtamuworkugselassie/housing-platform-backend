package com.housingplatform.property.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Changes to one scene. A field left out (or null) is left as it is. {@code sortOrder} is the
 * scene's new position, counted from 0; the other scenes move to make room.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PropertyTourSceneUpdateRequest {
    private String title;
    private Integer sortOrder;
    private Double initialYaw;
}
