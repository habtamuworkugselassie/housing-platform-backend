package com.housingplatform.publicsupport.rag;

import com.housingplatform.publicsupport.dto.SupportRagIndexEvents;

public interface SupportRagIndexEventListener {

    void onOrganization(SupportRagIndexEvents.RagIndexOrganizationEvent e);

    void onProperty(SupportRagIndexEvents.RagIndexPropertyEvent e);

    void onSponsorship(SupportRagIndexEvents.RagIndexSponsorshipEvent e);

    void onDelete(SupportRagIndexEvents.RagDeleteRagSourceEvent e);
}
