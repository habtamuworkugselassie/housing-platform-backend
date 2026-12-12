package com.housingplatform.reservation.service.impl;

import com.housingplatform.reservation.service.ReservationReminderJob;
import com.housingplatform.reservation.service.ReservationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** See {@link ReservationReminderJob}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReservationReminderJobImpl implements ReservationReminderJob {

    private final ReservationService service;

    @Override
    @Scheduled(cron = "0 30 9 * * MON-FRI", zone = "Africa/Addis_Ababa")
    public void run() {
        try {
            int freed = service.expireBoothHolds();
            if (freed > 0) log.info("Booth holds expired on {} reservation(s)", freed);
            int n = service.sendDueReminders(5, 2);
            if (n > 0) log.info("Sent {} sponsorship reservation reminder(s)", n);
            int due = service.sendPaymentDueReminders();
            if (due > 0) log.info("Sent {} payment-due email(s)", due);
        } catch (Exception e) {
            log.error("Reservation reminders failed: {}", e.getMessage());
        }
    }
}
