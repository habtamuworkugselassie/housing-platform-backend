package com.housingplatform.identity.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.dto.OrganizationRequest;
import com.housingplatform.identity.dto.OrganizationResponse;

/**
 * Maps {@link Organization} / {@link OrganizationContact} to API DTOs. Contact fields are stored in
 * {@link OrganizationContact} but exposed flat on {@link OrganizationResponse} for backward
 * compatibility.
 */
public interface OrganizationMapper {

    Organization toEntity(OrganizationRequest request);

    /** Updates only non-null fields from the request (same behavior as MapStruct IGNORE). */
    void updateEntity(Organization organization, OrganizationRequest request);

    OrganizationResponse toResponse(Organization organization);
}
