package com.housingplatform.publicsupport.dto;

import com.housingplatform.identity.domain.Organization;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record OrgDirectoryData(List<Organization> companies, Map<UUID, RatingAgg> reviewStats) {}
