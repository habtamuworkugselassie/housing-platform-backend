package com.housingplatform.reservation.service;

import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.dto.SponsorshipApplicationEvents;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import java.util.Optional;

/**
 * Makes sure every granted sponsorship application has a reservation behind it.
 *
 * <p>A reservation that is paid grants its application ({@link ReservationApplicationSync}). The
 * other way round did not exist: an admin could grant a package directly and the organization ended
 * up a sponsor with no reservation, so its portal showed nothing and no booth could be assigned.
 * Here a granted application is linked to the organization's open reservation for the same package,
 * or, when there is none, given a complimentary one: settled, nothing owed and no payment entries.
 * Withdrawing the application cancels a complimentary reservation with it; a reservation the
 * organization is paying for is never touched from this side.
 */
public interface ApplicationReservationService {

    /** An application was approved: link it to its reservation, or give it a complimentary one. */
    void onApproved(SponsorshipApplicationEvents.Approved event);

    /** An application was cancelled or rejected: cancel its complimentary reservation, if any. */
    void onWithdrawn(SponsorshipApplicationEvents.Withdrawn event);

    /**
     * Links the application to its reservation, creating a complimentary one when the organization
     * has no open reservation for the package. Safe to call again: a linked application is left as
     * it is.
     */
    Optional<SponsorshipReservation> ensureReservation(SponsorshipApplication application);

    /**
     * Gives a reservation to every granted application that still has none, so sponsorships granted
     * before the link existed show up in the portal. Returns how many were handled.
     */
    int backfill();
}
