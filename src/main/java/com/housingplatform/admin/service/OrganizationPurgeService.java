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
 * <p>Two kinds of link are the exception, because the row on the other side is not owned by the
 * organization: a user account that belonged to it is kept and only detached, and a booth it held
 * is released back to the floor plan.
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
