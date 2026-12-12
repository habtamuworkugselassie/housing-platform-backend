package com.housingplatform.reservation.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.domain.SponsorshipApplication.ApplicationStatus;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.SponsorshipApplicationEvents;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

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
@Component
@RequiredArgsConstructor
@Slf4j
public class ApplicationReservationService {

    /** Marks a reservation created for a package an admin granted directly. */
    public static final String SOURCE_ADMIN_GRANT = "admin-grant";

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SponsorshipApplicationRepository applications;
    private final SponsorshipReservationRepository reservations;
    private final UserRepository users;
    private final ReservationOrganizationLinker linker;
    private final BoothService boothService;

    @EventListener
    @Transactional
    public void onApproved(SponsorshipApplicationEvents.Approved event) {
        applications.findById(event.applicationId()).ifPresent(this::ensureReservation);
    }

    @EventListener
    @Transactional
    public void onWithdrawn(SponsorshipApplicationEvents.Withdrawn event) {
        applications
                .findById(event.applicationId())
                .map(SponsorshipApplication::getReservationId)
                .flatMap(reservations::findById)
                .filter(r -> r.isComplimentary() && r.getStatus() != Status.CANCELLED)
                .ifPresent(
                        r -> {
                            r.setStatus(Status.CANCELLED);
                            r.setStatusChangedAt(LocalDateTime.now());
                            reservations.save(r);
                            boothService.release(r.getId());
                            log.info(
                                    "Complimentary reservation {} cancelled with its application",
                                    r.getReference());
                        });
    }

    /**
     * Links the application to its reservation, creating a complimentary one when the organization
     * has no open reservation for the package. Safe to call again: a linked application is left as
     * it is.
     */
    @Transactional
    public Optional<SponsorshipReservation> ensureReservation(SponsorshipApplication application) {
        if (application.getStatus() != ApplicationStatus.APPROVED
                || application.getOrganization() == null
                || application.getSponsorship() == null) {
            return Optional.empty();
        }
        if (application.getReservationId() != null) {
            Optional<SponsorshipReservation> linked =
                    reservations
                            .findById(application.getReservationId())
                            .filter(r -> r.getStatus() != Status.CANCELLED);
            if (linked.isPresent()) return linked;
        }
        Organization org = application.getOrganization();
        Sponsorship pkg = application.getSponsorship();
        SponsorshipReservation reservation =
                reservations.findByOrganizationIdOrderByCreatedAtDesc(org.getId()).stream()
                        .filter(r -> r.getStatus() != Status.CANCELLED)
                        .filter(
                                r ->
                                        r.getSponsorship() != null
                                                && pkg.getId().equals(r.getSponsorship().getId()))
                        .findFirst()
                        .orElseGet(() -> createComplimentary(application, org, pkg));
        application.setReservationId(reservation.getId());
        applications.save(application);
        return Optional.of(reservation);
    }

    private SponsorshipReservation createComplimentary(
            SponsorshipApplication application, Organization org, Sponsorship pkg) {
        List<User> team = users.findByOrganizationId(org.getId());
        User contact = team.isEmpty() ? null : team.get(0);
        String contactName =
                contact == null
                        ? org.getName()
                        : (nullToEmpty(contact.getFirstName())
                                        + " "
                                        + nullToEmpty(contact.getLastName()))
                                .trim();
        String email =
                contact != null && contact.getEmail() != null && !contact.getEmail().isBlank()
                        ? contact.getEmail()
                        : org.getContact() != null && org.getContact().getEmail() != null
                                ? org.getContact().getEmail()
                                : "";
        LocalDateTime now = LocalDateTime.now();
        SponsorshipReservation r =
                reservations.save(
                        SponsorshipReservation.builder()
                                .reference(newReference())
                                .sponsorship(pkg)
                                .packageName(pkg.getName())
                                .packageType(pkg.getType() != null ? pkg.getType().name() : null)
                                // Nothing is owed and nothing was paid: totals and reminders ignore
                                // it.
                                .amount(BigDecimal.ZERO)
                                .amountPaid(BigDecimal.ZERO)
                                .complimentary(true)
                                .currency("ETB")
                                .company(org.getName())
                                .contactName(contactName.isBlank() ? org.getName() : contactName)
                                .email(email.trim())
                                .phone(contact != null ? contact.getPhoneNumber() : null)
                                .locale("en")
                                .status(Status.PAID)
                                .adminNotes(
                                        "Granted by an admin without payment"
                                                + (application.getNotes() == null
                                                                || application.getNotes().isBlank()
                                                        ? ""
                                                        : ": " + application.getNotes().trim()))
                                .source(SOURCE_ADMIN_GRANT)
                                .reminderCount(0)
                                .statusChangedAt(now)
                                .signedAt(now)
                                .paidAt(now)
                                .organization(org)
                                .build());
        try {
            if (!r.getEmail().isBlank()) linker.linkLead(r);
        } catch (RuntimeException e) {
            // The lead list is a convenience; the reservation stands without it.
            log.warn(
                    "Lead for complimentary reservation {} not linked: {}",
                    r.getReference(),
                    e.getMessage());
        }
        log.info(
                "Complimentary reservation {} created for {} ({})",
                r.getReference(),
                org.getName(),
                pkg.getName());
        return reservations.save(r);
    }

    /**
     * Gives a reservation to every granted application that still has none, so sponsorships granted
     * before the link existed show up in the portal. Returns how many were handled.
     */
    @Transactional
    public int backfill() {
        LocalDateTime now = LocalDateTime.now();
        int n = 0;
        for (SponsorshipApplication a : applications.findByStatus(ApplicationStatus.APPROVED)) {
            if (a.getReservationId() != null
                    || a.getEndDate() == null
                    || a.getEndDate().isBefore(now)) {
                continue;
            }
            if (ensureReservation(a).isPresent()) n++;
        }
        return n;
    }

    private String newReference() {
        for (int i = 0; i < 20; i++) {
            StringBuilder sb = new StringBuilder("RSV-");
            for (int k = 0; k < 6; k++)
                sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            if (!reservations.existsByReferenceIgnoreCase(sb.toString())) return sb.toString();
        }
        throw new IllegalStateException("Could not allocate a reservation reference");
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
