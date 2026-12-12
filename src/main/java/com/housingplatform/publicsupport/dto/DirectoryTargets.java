package com.housingplatform.publicsupport.dto;

import com.housingplatform.identity.domain.Organization;
import java.util.Set;

/**
 * What to include in the ranked marketplace directory: organizations (optionally filtered by type),
 * properties, or both. Empty {@code organizationTypesFilter} means all organization types.
 */
public record DirectoryTargets(
        boolean includeOrganizations,
        boolean includeProperties,
        Set<Organization.OrganizationType> organizationTypesFilter) {}
