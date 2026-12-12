package com.housingplatform.reservation.service;

import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationPaidEvent;

/**
 * Keeps the organization's sponsorship application in step with its reservation: a request files a
 * pending application for the package, a cancellation withdraws it, and full payment grants it
 * (which also lists the organization publicly). The application therefore stays pending for as long
 * as money is outstanding.
 */
public interface ReservationApplicationSync {

    void sync(SponsorshipReservation r);

    /** Online payments report through the paid event; a full payment grants the application. */
    void onPaid(ReservationPaidEvent event);
}
