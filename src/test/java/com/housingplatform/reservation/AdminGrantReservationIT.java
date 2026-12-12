package com.housingplatform.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.dto.AdminAssignSponsorshipRequest;
import com.housingplatform.identity.dto.SponsorshipApplicationEvents;
import com.housingplatform.identity.dto.SponsorshipApplicationResponse;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.identity.service.SponsorshipService;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos.ExhibitorRow;
import com.housingplatform.reservation.dto.ReservationDtos.ReserveRequest;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.ApplicationReservationService;
import com.housingplatform.reservation.service.ReservationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A package an admin grants directly has a reservation behind it, the same as a paid one. */
class AdminGrantReservationIT extends BaseIntegrationTest {

    @Autowired SponsorshipService sponsorships;
    @Autowired SponsorshipRepository packages;
    @Autowired OrganizationRepository organizations;
    @Autowired SponsorshipApplicationRepository applications;
    @Autowired SponsorshipReservationRepository reservationRepo;
    @Autowired ReservationService reservations;
    @Autowired ApplicationReservationService applicationReservations;

    private Sponsorship pkg(String name) {
        return packages.save(
                Sponsorship.builder()
                        .name(name + " " + System.nanoTime())
                        .type(Sponsorship.SponsorshipType.SILVER)
                        .basePrice(new BigDecimal("450000"))
                        .status(Sponsorship.SponsorshipStatus.ACTIVE)
                        .build());
    }

    private Organization org(String name) {
        return organizations.saveAndFlush(
                Organization.builder()
                        .name(name)
                        .registrationNumber("R-" + UUID.randomUUID())
                        .type(Organization.OrganizationType.SUPPLIER)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }

    private SponsorshipApplicationResponse grant(Organization org, Sponsorship pkg) {
        return sponsorships.assignOrganizationToSponsorship(
                AdminAssignSponsorshipRequest.builder()
                        .organizationId(org.getId())
                        .sponsorshipId(pkg.getId())
                        .startDate(LocalDate.now())
                        .endDate(LocalDate.now().plusMonths(2))
                        .notes("Approved by admin")
                        .autoApprove(true)
                        .build());
    }

    @Test
    void grantingAPackageCreatesAComplimentaryReservationThePortalLists() {
        Organization org = org("Granted Org " + System.nanoTime());
        Sponsorship pkg = pkg("IT Granted");

        SponsorshipApplicationResponse granted = grant(org, pkg);

        assertThat(granted.getStatus())
                .isEqualTo(SponsorshipApplication.ApplicationStatus.APPROVED);
        assertThat(granted.getReservationId()).isNotNull();
        SponsorshipReservation r =
                reservationRepo.findById(granted.getReservationId()).orElseThrow();
        assertThat(r.isComplimentary()).isTrue();
        assertThat(r.getStatus()).isEqualTo(SponsorshipReservation.Status.PAID);
        assertThat(r.getAmount()).isEqualByComparingTo("0");
        assertThat(r.getAmountPaid()).isEqualByComparingTo("0");

        List<ExhibitorRow> mine = reservations.forOrganization(org.getId());
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).isComplimentary()).isTrue();
        assertThat(mine.get(0).getStatus()).isEqualTo("PAID");
        assertThat(mine.get(0).getPackageName()).isEqualTo(pkg.getName());

        // Running the backfill afterwards changes nothing: the application is already linked.
        applicationReservations.backfill();
        assertThat(reservations.forOrganization(org.getId())).hasSize(1);
    }

    @Test
    void cancellingTheGrantCancelsItsReservationAndGrantingAgainStartsAFreshOne() {
        Organization org = org("Regranted Org " + System.nanoTime());
        Sponsorship pkg = pkg("IT Regranted");
        SponsorshipApplicationResponse first = grant(org, pkg);

        SponsorshipApplication application = applications.findById(first.getId()).orElseThrow();
        application.setStatus(SponsorshipApplication.ApplicationStatus.CANCELLED);
        applications.saveAndFlush(application);
        applicationReservations.onWithdrawn(
                new SponsorshipApplicationEvents.Withdrawn(first.getId()));
        assertThat(reservationRepo.findById(first.getReservationId()).orElseThrow().getStatus())
                .isEqualTo(SponsorshipReservation.Status.CANCELLED);

        SponsorshipApplicationResponse second = grant(org, pkg);
        assertThat(second.getReservationId()).isNotNull().isNotEqualTo(first.getReservationId());
        assertThat(reservations.forOrganization(org.getId()))
                .extracting(ExhibitorRow::getStatus)
                .containsExactlyInAnyOrder("PAID", "CANCELLED");
    }

    @Test
    void aReservationPaidInFullIsTheOneItsApplicationIsLinkedTo() {
        Sponsorship pkg = pkg("IT Paid");
        ReserveRequest req = new ReserveRequest();
        req.setSponsorshipId(pkg.getId());
        req.setCompany("Paying Org " + System.nanoTime());
        req.setContactName("Hana Bekele");
        req.setEmail("payer-" + System.nanoTime() + "@example.com");
        req.setLocale("en");
        String reference = reservations.reserve(req).getReference();
        SponsorshipReservation r =
                reservationRepo.findByReferenceIgnoreCase(reference).orElseThrow();

        // The request files a pending application that already points at the reservation.
        List<SponsorshipApplication> filed =
                applications.findByOrganizationIdOrderByCreatedAtDesc(r.getOrganization().getId());
        assertThat(filed).hasSize(1);
        assertThat(filed.get(0).getReservationId()).isEqualTo(r.getId());
        assertThat(r.isComplimentary()).isFalse();
    }
}
