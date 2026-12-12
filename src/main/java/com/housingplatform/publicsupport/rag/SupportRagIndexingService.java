package com.housingplatform.publicsupport.rag;

import java.util.UUID;

public interface SupportRagIndexingService {

    boolean isEnabled();

    void indexOrganization(UUID organizationId);

    void indexProperty(UUID propertyId);

    void indexSponsorship(UUID sponsorshipId);

    void delete(SupportRagSourceType type, UUID sourceId);
}
