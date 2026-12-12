package com.housingplatform.reservation.service;

import com.housingplatform.identity.service.SponsorshipService;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Keeps the organization's sponsorship application in step with its reservation: a request files a
 * pending application for the package, a cancellation withdraws it, and full payment grants it
 * (which also lists the organization publicly). The application therefore stays pending for as long
 * as money is outstanding.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReservationApplicationSync {

    private final SponsorshipReservationRepository reservations;
    private final SponsorshipService sponsorships;
    private final com.housingplatform.identity.repository.SponsorshipApplicationRepository
            applicationRepository;

    @Transactional
    public void sync(SponsorshipReservation r) {
        if (r.getOrganization() == null || r.getSponsorship() == null) return;
        try {
            String ref = "Reservation " + r.getReference();
            if (r.getStatus() == Status.CANCELLED) {
                sponsorships.cancelPendingFromReservation(
                        r.getOrganization().getId(), ref + " cancelled");
            } else if (r.getStatus() == Status.PAID) {
                link(
                        sponsorships.grantFromReservation(
                                r.getOrganization().getId(),
                                r.getSponsorship().getId(),
                                ref + " paid in full"),
                        r);
            } else {
                link(
                        sponsorships.applyFromReservation(
                                r.getOrganization().getId(),
                                r.getSponsorship().getId(),
                                ref,
                                r.getAmount()),
                        r);
            }
        } catch (RuntimeException e) {
            // The reservation itself must not fail because the application record could not follow.
            log.warn(
                    "Sponsorship application for {} not synced: {}",
                    r.getReference(),
                    e.getMessage());
        }
    }

    /**
     * Records which reservation the application follows, so the two are no longer matched by guess.
     */
    private void link(
            com.housingplatform.identity.dto.SponsorshipApplicationResponse application,
            SponsorshipReservation r) {
        if (application == null || application.getId() == null) return;
        applicationRepository
                .findById(application.getId())
                .filter(a -> !r.getId().equals(a.getReservationId()))
                .ifPresent(
                        a -> {
                            a.setReservationId(r.getId());
                            applicationRepository.save(a);
                        });
    }

    /** Online payments report through the paid event; a full payment grants the application. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPaid(ReservationPaidEvent event) {
        reservations.findById(event.reservationId()).ifPresent(this::sync);
    }
}
