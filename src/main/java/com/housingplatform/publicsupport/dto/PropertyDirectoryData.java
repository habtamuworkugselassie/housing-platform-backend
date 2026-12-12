package com.housingplatform.publicsupport.dto;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.property.domain.Property;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record PropertyDirectoryData(
        List<Property> properties,
        Map<UUID, RatingAgg> propertyReviewStats,
        Map<UUID, Organization> listingOrganizationsById) {}
