package com.housingplatform.reservation.service;

/** Once a morning (Addis time): nudge reservations that have gone quiet for five business days. */
public interface ReservationReminderJob {

    void run();
}
