package com.housingplatform.reservation.service.impl;

import com.housingplatform.reservation.service.ApplicationReservationBackfill;
import com.housingplatform.reservation.service.ApplicationReservationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** See {@link ApplicationReservationBackfill}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ApplicationReservationBackfillImpl implements ApplicationReservationBackfill {

    private final ApplicationReservationService service;

    @Value("${app.sponsorship.reservation-backfill-on-start:true}")
    private boolean enabled;

    @Override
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
