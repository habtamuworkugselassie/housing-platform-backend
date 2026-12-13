package com.housingplatform.admin.service;

import com.housingplatform.admin.dto.OrganizationPurgeDtos.OrgRow;
import com.housingplatform.admin.dto.OrganizationPurgeDtos.Preview;
import com.housingplatform.admin.dto.OrganizationPurgeDtos.Result;
import java.util.List;
import java.util.UUID;

/**
 * Deletes an organization that is sample or test data, together with every record linked to it: its
 * listings, orders and quote requests, tenders and bids, projects, buildings, reservations,
 * contacts, media and so on. The linked records are found from the database's own foreign keys, so
 * a table added later is covered without changing this code.
 *
 * <p>The organization's user accounts are deleted with it, together with what those users did as
 * buyers. Three things are kept, because they are not the organization's to take: an
 * administrator's account is only detached, a booth the organization held is released back to the
 * floor plan, and a record a deleted user merely touched (a task assigned to them, say) stays and
 * forgets the user.
 */
public interface OrganizationPurgeService {

    /**
     * Organizations to choose from, newest first; {@code q} filters by name or registration number.
     */
    List<OrgRow> list(String q);

    /** What deleting the organization would remove; changes nothing. */
    Preview preview(UUID organizationId);

    /**
     * Deletes the organization and everything linked to it, in one transaction. {@code confirmName}
     * must be the organization's exact name.
     */
    Result purge(UUID organizationId, String confirmName);
}
