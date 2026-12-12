package com.housingplatform.reservation.service;

/**
 * On start-up, gives a reservation to granted sponsorship applications that have none (those
 * granted before applications and reservations were linked). It finds nothing to do once every
 * granted application is linked, and a failure never stops the application from starting. Set
 * {@code app.sponsorship.reservation-backfill-on-start=false} to switch it off.
 */
public interface ApplicationReservationBackfill {

    void run();
}
