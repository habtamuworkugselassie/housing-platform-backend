package com.housingplatform.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.domain.SponsorshipApplication.ApplicationStatus;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.SponsorshipApplicationEvents;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.impl.ApplicationReservationServiceImpl;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApplicationReservationServiceTest {

    @Mock private SponsorshipApplicationRepository applications;
    @Mock private SponsorshipReservationRepository reservations;
    @Mock private UserRepository users;
    @Mock private ReservationOrganizationLinker linker;
    @Mock private BoothService boothService;
    @InjectMocks private ApplicationReservationServiceImpl service;

    private Organization org;
    private Sponsorship pkg;
    private SponsorshipApplication application;

    @BeforeEach
    void setUp() {
        org = Organization.builder().name("Dream Teams Trading PLC").build();
        org.setId(UUID.randomUUID());
        pkg =
                Sponsorship.builder()
                        .name("Exclusive Sponsor")
                        .basePrice(new BigDecimal("5000000"))
                        .build();
        pkg.setId(UUID.randomUUID());
        application =
                SponsorshipApplication.builder()
                        .organization(org)
                        .sponsorship(pkg)
                        .status(ApplicationStatus.APPROVED)
                        .startDate(LocalDateTime.now().minusDays(1))
                        .endDate(LocalDateTime.now().plusMonths(1))
                        .notes("Approved by admin")
                        .build();
        application.setId(UUID.randomUUID());
        when(applications.findById(application.getId())).thenReturn(Optional.of(application));
        when(reservations.save(any(SponsorshipReservation.class)))
                .thenAnswer(
                        inv -> {
                            SponsorshipReservation r = inv.getArgument(0);
                            if (r.getId() == null) r.setId(UUID.randomUUID());
                            return r;
                        });
        User contact = new User();
        contact.setFirstName("Habtamu");
        contact.setLastName("Worku");
        contact.setEmail("owner@example.com");
        when(users.findByOrganizationId(org.getId())).thenReturn(List.of(contact));
    }

    private SponsorshipReservation reservation(
            Status status, Sponsorship sponsorship, boolean free) {
        SponsorshipReservation r =
                SponsorshipReservation.builder()
                        .reference("RSV-TEST01")
                        .sponsorship(sponsorship)
                        .status(status)
                        .complimentary(free)
                        .amount(BigDecimal.TEN)
                        .amountPaid(BigDecimal.ZERO)
                        .organization(org)
                        .build();
        r.setId(UUID.randomUUID());
        return r;
    }

    @Test
    void aPackageGrantedDirectlyGetsAComplimentaryReservationWithNothingOwed() {
        when(reservations.findByOrganizationIdOrderByCreatedAtDesc(org.getId()))
                .thenReturn(List.of());

        service.onApproved(new SponsorshipApplicationEvents.Approved(application.getId()));

        ArgumentCaptor<SponsorshipReservation> saved =
                ArgumentCaptor.forClass(SponsorshipReservation.class);
        verify(reservations, atLeastOnce()).save(saved.capture());
        SponsorshipReservation r = saved.getValue();
        assertThat(r.isComplimentary()).isTrue();
        assertThat(r.getStatus()).isEqualTo(Status.PAID);
        assertThat(r.getAmount()).isEqualByComparingTo("0");
        assertThat(r.getAmountPaid()).isEqualByComparingTo("0");
        assertThat(r.outstanding()).isEqualByComparingTo("0");
        assertThat(r.getOrganization()).isSameAs(org);
        assertThat(r.getPackageName()).isEqualTo("Exclusive Sponsor");
        assertThat(r.getCompany()).isEqualTo("Dream Teams Trading PLC");
        assertThat(r.getContactName()).isEqualTo("Habtamu Worku");
        assertThat(r.getEmail()).isEqualTo("owner@example.com");
        assertThat(r.getSource()).isEqualTo(ApplicationReservationServiceImpl.SOURCE_ADMIN_GRANT);
        assertThat(r.getReference()).startsWith("RSV-");
        assertThat(application.getReservationId()).isEqualTo(r.getId());
        verify(applications).save(application);
    }

    @Test
    void anApplicationGrantedByItsReservationIsLinkedToThatReservationNotGivenASecondOne() {
        SponsorshipReservation paying = reservation(Status.PAID, pkg, false);
        when(reservations.findByOrganizationIdOrderByCreatedAtDesc(org.getId()))
                .thenReturn(List.of(paying));

        service.onApproved(new SponsorshipApplicationEvents.Approved(application.getId()));

        assertThat(application.getReservationId()).isEqualTo(paying.getId());
        verify(reservations, never()).save(any(SponsorshipReservation.class));
    }

    @Test
    void aCancelledReservationOrOneForAnotherPackageDoesNotCountAsTheReservation() {
        Sponsorship other = Sponsorship.builder().name("Silver").build();
        other.setId(UUID.randomUUID());
        when(reservations.findByOrganizationIdOrderByCreatedAtDesc(org.getId()))
                .thenReturn(
                        List.of(
                                reservation(Status.CANCELLED, pkg, false),
                                reservation(Status.SIGNED, other, false)));

        Optional<SponsorshipReservation> result = service.ensureReservation(application);

        assertThat(result).isPresent();
        assertThat(result.get().isComplimentary()).isTrue();
    }

    @Test
    void ensuringTwiceKeepsTheReservationAlreadyLinked() {
        SponsorshipReservation linked = reservation(Status.PAID, pkg, true);
        application.setReservationId(linked.getId());
        when(reservations.findById(linked.getId())).thenReturn(Optional.of(linked));

        assertThat(service.ensureReservation(application)).containsSame(linked);
        verify(reservations, never()).save(any(SponsorshipReservation.class));
        verify(applications, never()).save(any(SponsorshipApplication.class));
    }

    @Test
    void aPendingApplicationIsStillALeadAndGetsNoReservation() {
        application.setStatus(ApplicationStatus.PENDING);
        assertThat(service.ensureReservation(application)).isEmpty();
        verify(reservations, never()).save(any(SponsorshipReservation.class));
    }

    @Test
    void withdrawingTheApplicationCancelsItsComplimentaryReservationAndFreesTheBooths() {
        SponsorshipReservation free = reservation(Status.PAID, pkg, true);
        application.setReservationId(free.getId());
        application.setStatus(ApplicationStatus.CANCELLED);
        when(reservations.findById(free.getId())).thenReturn(Optional.of(free));

        service.onWithdrawn(new SponsorshipApplicationEvents.Withdrawn(application.getId()));

        assertThat(free.getStatus()).isEqualTo(Status.CANCELLED);
        verify(boothService).release(free.getId());
    }

    @Test
    void withdrawingTheApplicationLeavesAReservationTheOrganizationIsPayingForAlone() {
        SponsorshipReservation paying = reservation(Status.DEPOSIT_PAID, pkg, false);
        application.setReservationId(paying.getId());
        application.setStatus(ApplicationStatus.CANCELLED);
        when(reservations.findById(paying.getId())).thenReturn(Optional.of(paying));

        service.onWithdrawn(new SponsorshipApplicationEvents.Withdrawn(application.getId()));

        assertThat(paying.getStatus()).isEqualTo(Status.DEPOSIT_PAID);
        verify(boothService, never()).release(any());
    }

    @Test
    void backfillCoversGrantedApplicationsThatAreStillRunningAndHaveNoReservation() {
        SponsorshipApplication expired =
                SponsorshipApplication.builder()
                        .organization(org)
                        .sponsorship(pkg)
                        .status(ApplicationStatus.APPROVED)
                        .startDate(LocalDateTime.now().minusYears(2))
                        .endDate(LocalDateTime.now().minusYears(1))
                        .build();
        expired.setId(UUID.randomUUID());
        when(applications.findByStatus(ApplicationStatus.APPROVED))
                .thenReturn(List.of(application, expired));
        when(reservations.findByOrganizationIdOrderByCreatedAtDesc(org.getId()))
                .thenReturn(List.of());

        assertThat(service.backfill()).isEqualTo(1);
        assertThat(application.getReservationId()).isNotNull();
        assertThat(expired.getReservationId()).isNull();
    }
}
