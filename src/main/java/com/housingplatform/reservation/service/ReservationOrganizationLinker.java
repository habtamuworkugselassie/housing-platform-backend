package com.housingplatform.reservation.service;

import com.housingplatform.exhibition.domain.ExhibitionInterest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import java.util.UUID;

/**
 * Every reservation belongs to an organization from the moment it is created: the one an admin
 * picked, else the one the contact already has (by account or contact email), else a new one built
 * from the reservation. The organization stays PENDING_APPROVAL (not public) until a payment
 * provisions the exhibitor account.
 */
public interface ReservationOrganizationLinker {

    Organization link(SponsorshipReservation r, UUID chosenOrganizationId);

    /**
     * Every reservation is also a lead: reuse the organization's (or contact's) latest interest
     * registration, else record one so the Leads page stays the complete contact list.
     */
    ExhibitionInterest linkLead(SponsorshipReservation r);

    /** Links a lead to every reservation that still has none; returns how many were linked. */
    int linkAllMissingLeads();

    /** Links every reservation that still has no organization; returns how many were linked. */
    int linkAllMissing();

    Organization findOrCreate(SponsorshipReservation r);
}
