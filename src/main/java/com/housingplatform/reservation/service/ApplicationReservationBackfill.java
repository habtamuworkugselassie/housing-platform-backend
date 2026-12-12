package com.housingplatform.reservation.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * On start-up, gives a reservation to granted sponsorship applications that have none (those
 * granted before applications and reservations were linked). It finds nothing to do once every
 * granted application is linked, and a failure never stops the application from starting. Set
 * {@code app.sponsorship.reservation-backfill-on-start=false} to switch it off.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ApplicationReservationBackfill {

    private final ApplicationReservationService service;

    @Value("${app.sponsorship.reservation-backfill-on-start:true}")
    private boolean enabled;

    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        if (!enabled) return;
        try {
            int n = service.backfill();
            if (n > 0) log.info("Linked {} granted sponsorship application(s) to a reservation", n);
        } catch (RuntimeException e) {
            log.warn("Sponsorship reservation backfill skipped: {}", e.getMessage());
        }
    }
}
