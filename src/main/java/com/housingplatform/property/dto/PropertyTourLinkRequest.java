package com.housingplatform.property.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Sets a property's external tour link; null or blank clears it. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PropertyTourLinkRequest {
    private String externalUrl;
}
