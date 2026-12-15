package com.housingplatform.reservation.service;

import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import java.util.List;

/**
 * Keeps the ledger in step with a sponsorship reservation's money: online payments, a package given
 * without payment, and payments an admin recorded by hand, which go to finance for a second
 * person's approval before they are posted.
 */
public interface ReservationLedgerBook {

    /**
     * Records what is true now and not yet in the ledger, and proposes any offline payment that has
     * not been proposed. Safe to call again: each fact is recorded once.
     */
    void sync(SponsorshipReservation reservation);

    /** The facts {@link #sync} would record directly. */
    List<LedgerPosting> facts(SponsorshipReservation reservation);
}
