package com.housingplatform.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.exhibition.dto.AdminExhibitionInterestResponse;
import com.housingplatform.exhibition.dto.ExhibitionInterestRequest;
import com.housingplatform.exhibition.dto.ExhibitionInterestResponse;
import com.housingplatform.exhibition.repository.ExhibitionInterestRepository;
import com.housingplatform.exhibition.service.AdminExhibitionInterestService;
import com.housingplatform.exhibition.service.ExhibitionInterestService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.PasswordResetTokenRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos;
import com.housingplatform.reservation.dto.ReservationDtos.AdminRow;
import com.housingplatform.reservation.dto.ReservationDtos.AdminUpdate;
import com.housingplatform.reservation.dto.ReservationDtos.ReserveRequest;
import com.housingplatform.reservation.exceptions.ExistingReservationException;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.ExhibitorProvisioningService;
import com.housingplatform.reservation.service.ReservationMailService;
import com.housingplatform.reservation.service.ReservationService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** A paid reservation becomes an exhibitor account whose uploads wait for admin review. */
@AutoConfigureMockMvc
class ExhibitorProvisioningIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired SponsorshipRepository packages;
    @Autowired ReservationService reservations;
    @Autowired SponsorshipReservationRepository reservationRepo;
    @Autowired ExhibitorProvisioningService provisioning;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired SponsorshipApplicationRepository applications;
    @Autowired PasswordResetTokenRepository tokens;
    @Autowired JwtTokenProvider jwt;
    @Autowired ExhibitionInterestService interestService;
    @Autowired AdminExhibitionInterestService adminLeads;

    @Autowired ExhibitionInterestRepository leadRepository;

    @Autowired ReservationMailService reservationMail;
    @Autowired OrganizationService organizationService;

    @Test
    void paidReservationBecomesAnExhibitorAccountWithReviewedMedia() throws Exception {
        Sponsorship pkg =
                packages.save(
                        Sponsorship.builder()
                                .name("IT Silver " + System.nanoTime())
                                .type(Sponsorship.SponsorshipType.SILVER)
                                .basePrice(new BigDecimal("450000"))
                                .status(Sponsorship.SponsorshipStatus.ACTIVE)
                                .build());
        String email = "lead-" + System.nanoTime() + "@example.com";
        ReserveRequest req = new ReserveRequest();
        req.setSponsorshipId(pkg.getId());
        req.setCompany("Abay Steel PLC");
        req.setContactName("Hana Bekele");
        req.setEmail(email);
        req.setPhone("0911000000");
        req.setLocale("en");
        String reference = reservations.reserve(req).getReference();
        SponsorshipReservation r =
                reservationRepo.findByReferenceIgnoreCase(reference).orElseThrow();
        // Linked from the first minute, long before any payment.
        assertThat(r.getOrganization()).isNotNull();
        assertThat(r.getOrganization().getName()).isEqualTo("Abay Steel PLC");
        assertThat(r.getOrganization().getStatus())
                .isEqualTo(Organization.OrganizationStatus.PENDING_APPROVAL);
        // ...and it is a lead too, so the Leads page lists every contact.
        assertThat(r.getInterest()).isNotNull();
        assertThat(r.getInterest().getInterestType()).isEqualTo("exhibitor");
        assertThat(r.getInterest().getOrganization().getId())
                .isEqualTo(r.getOrganization().getId());
        MvcResult lookup =
                mockMvc.perform(get("/api/v1/organizations/lookup").param("q", "abay")).andReturn();
        assertThat(lookup.getResponse().getStatus()).isEqualTo(200);
        assertThat(lookup.getResponse().getContentAsString())
                .contains("Abay Steel PLC")
                .contains("PENDING_APPROVAL");
        MvcResult byEmail =
                mockMvc.perform(get("/api/v1/organizations/match").param("email", email))
                        .andReturn();
        assertThat(byEmail.getResponse().getContentAsString())
                .contains("Abay Steel PLC")
                .contains("\"matchedBy\":\"email\"");
        MvcResult byPhone =
                mockMvc.perform(
                                get("/api/v1/organizations/match")
                                        .param("phone", "+251 911 000 000"))
                        .andReturn();
        assertThat(byPhone.getResponse().getContentAsString()).contains("\"matchedBy\":\"phone\"");
        MvcResult none =
                mockMvc.perform(get("/api/v1/organizations/match").param("name", "Nobody Ltd"))
                        .andReturn();
        assertThat(none.getResponse().getStatus()).isEqualTo(204);

        // Before any payment the account is refused.
        try {
            provisioning.provision(r.getId(), false);
            throw new AssertionError("expected refusal before payment");
        } catch (BusinessException expected) {
        }

        AdminUpdate signed = new AdminUpdate();
        signed.setStatus("SIGNED");
        AdminRow signedRow = reservations.update(r.getId(), signed);
        assertThat(signedRow.getStatus()).isEqualTo("SIGNED");
        // Signing starts the payment clock: ten business days, not yet overdue.
        assertThat(signedRow.getPaymentDueAt()).isAfter(java.time.LocalDateTime.now().plusDays(9));
        assertThat(signedRow.isOverdue()).isFalse();
        AdminUpdate due = new AdminUpdate();
        due.setPaymentDueAt("2026-01-05");
        assertThat(reservations.update(r.getId(), due).isOverdue()).isTrue();
        assertThat(reservations.pipeline().getOverdueCount()).isGreaterThanOrEqualTo(1);

        AdminUpdate u = new AdminUpdate();
        u.setAmountPaid(new BigDecimal("75000"));
        AdminRow row = reservations.update(r.getId(), u);
        assertThat(row.getStatus()).isEqualTo("DEPOSIT_PAID");

        AdminRow provisioned = provisioning.provision(r.getId(), false);
        assertThat(provisioned.getOrganizationId()).isNotNull();
        assertThat(provisioned.getExhibitorInvitedAt()).isNotNull();

        Organization org = organizations.findById(provisioned.getOrganizationId()).orElseThrow();
        assertThat(org.getName()).isEqualTo("Abay Steel PLC");
        assertThat(org.getContact().getEmail()).isEqualTo(email);
        // The application filed by the request stays pending while money is outstanding.
        assertThat(applications.findByOrganizationId(org.getId()))
                .anyMatch(
                        a ->
                                a.getStatus() == SponsorshipApplication.ApplicationStatus.PENDING
                                        && a.getSponsorship().getId().equals(pkg.getId()));
        assertThat(org.getStatus()).isNotEqualTo(Organization.OrganizationStatus.APPROVED);

        // Paid in full: the application is approved and the organization listed.
        AdminUpdate full = new AdminUpdate();
        full.setStatus("PAID");
        assertThat(reservations.update(r.getId(), full).getStatus()).isEqualTo("PAID");
        org = organizations.findById(org.getId()).orElseThrow();
        assertThat(org.getStatus()).isEqualTo(Organization.OrganizationStatus.APPROVED);
        User user = users.findByEmail(email).orElseThrow();
        assertThat(user.getFirstName()).isEqualTo("Hana");
        assertThat(user.getLastName()).isEqualTo("Bekele");
        assertThat(user.getOrganization().getId()).isEqualTo(org.getId());
        assertThat(org.getPrimaryContact().getId()).isEqualTo(user.getId());
        List<SponsorshipApplication> apps = applications.findByOrganizationId(org.getId());
        assertThat(apps)
                .anyMatch(
                        a ->
                                a.getStatus() == SponsorshipApplication.ApplicationStatus.APPROVED
                                        && a.getSponsorship().getId().equals(pkg.getId()));

        // It is now listed publicly as an exhibitor.
        MvcResult dir =
                mockMvc.perform(get("/api/v1/sponsorship-reservations/exhibitors")).andReturn();
        assertThat(dir.getResponse().getStatus()).isEqualTo(200);
        assertThat(dir.getResponse().getContentAsString())
                .contains("Abay Steel PLC")
                .contains("SILVER");

        // Second run without a re-invite leaves everything as it is.
        AdminRow again = provisioning.provision(r.getId(), false);
        assertThat(again.getOrganizationId()).isEqualTo(org.getId());
        assertThat(organizations.findByContactEmail(email)).hasSize(1);

        // The exhibitor signs in, sees its organization and reservation, and uploads a logo.
        String exhibitor =
                jwt.generateToken(
                        user.getId(),
                        email,
                        List.of(PortalScope.SUPPLIER),
                        List.of("SUPPLIER"),
                        org.getId());
        MvcResult mine =
                mockMvc.perform(
                                get("/api/v1/organizations/mine")
                                        .header("Authorization", "Bearer " + exhibitor))
                        .andReturn();
        assertThat(mine.getResponse().getStatus()).isEqualTo(200);
        assertThat(mine.getResponse().getContentAsString()).contains("Abay Steel PLC");
        MvcResult mineRes =
                mockMvc.perform(
                                get("/api/v1/sponsorship-reservations/mine")
                                        .header("Authorization", "Bearer " + exhibitor))
                        .andReturn();
        assertThat(mineRes.getResponse().getStatus()).isEqualTo(200);
        assertThat(mineRes.getResponse().getContentAsString()).contains(reference);

        MvcResult upload =
                mockMvc.perform(
                                multipart("/api/v1/organizations/" + org.getId() + "/media")
                                        .file(
                                                new MockMultipartFile(
                                                        "files",
                                                        "logo.png",
                                                        "image/png",
                                                        new byte[] {1, 2, 3}))
                                        .param("mediaKind", "LOGO")
                                        .header("Authorization", "Bearer " + exhibitor))
                        .andReturn();
        assertThat(upload.getResponse().getStatus()).isEqualTo(200);
        assertThat(upload.getResponse().getContentAsString())
                .contains("\"reviewStatus\":\"PENDING\"");

        // Anonymous visitors do not see the pending logo.
        MvcResult pub = mockMvc.perform(get("/api/v1/organizations/" + org.getId())).andReturn();
        assertThat(pub.getResponse().getStatus()).isEqualTo(200);
        assertThat(pub.getResponse().getContentAsString()).doesNotContain("logo.png");
        assertThat(pub.getResponse().getContentAsString()).contains("\"logoUrl\":null");

        // The exhibitor may not edit a stranger's organization, but may edit its own profile.
        String admin =
                jwt.generateToken(
                        UUID.randomUUID(),
                        "admin@example.com",
                        List.of(PortalScope.ADMIN),
                        List.of("ADMIN"));
        MvcResult pending =
                mockMvc.perform(
                                get("/api/v1/organizations/media-reviews/pending")
                                        .header("Authorization", "Bearer " + admin))
                        .andReturn();
        assertThat(pending.getResponse().getStatus()).isEqualTo(200);
        assertThat(pending.getResponse().getContentAsString()).contains("Abay Steel PLC");
        String attachmentId =
                pending.getResponse()
                        .getContentAsString()
                        .replaceAll(".*?\"id\":\"([^\"]+)\".*", "$1");

        MvcResult review =
                mockMvc.perform(
                                patch(
                                                "/api/v1/organizations/"
                                                        + org.getId()
                                                        + "/media/"
                                                        + attachmentId
                                                        + "/review")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"status\":\"APPROVED\"}")
                                        .header("Authorization", "Bearer " + admin))
                        .andReturn();
        assertThat(review.getResponse().getStatus()).isEqualTo(200);
        MvcResult pubAfter =
                mockMvc.perform(get("/api/v1/organizations/" + org.getId())).andReturn();
        assertThat(pubAfter.getResponse().getContentAsString())
                .contains("\"id\":\"" + attachmentId + "\"")
                .contains("\"reviewStatus\":\"APPROVED\"")
                .doesNotContain("\"logoUrl\":null");

        MvcResult edit =
                mockMvc.perform(
                                put("/api/v1/organizations/" + org.getId())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"name\":\"Abay Steel PLC\",\"type\":\"SUPPLIER\",\"city\":\"Addis"
                                                        + " Ababa\",\"description\":\"Steel for builders\"}")
                                        .header("Authorization", "Bearer " + exhibitor))
                        .andReturn();
        assertThat(edit.getResponse().getStatus()).isEqualTo(200);
        assertThat(edit.getResponse().getContentAsString()).contains("Steel for builders");
    }

    @Test
    void manualReservationAttachesTheChosenOrganization() {
        Organization existing =
                organizations.save(
                        Organization.builder()
                                .name("Existing Cement SC")
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        Sponsorship pkg =
                packages.save(
                        Sponsorship.builder()
                                .name("IT Gold " + System.nanoTime())
                                .type(Sponsorship.SponsorshipType.GOLD)
                                .basePrice(new BigDecimal("900000"))
                                .status(Sponsorship.SponsorshipStatus.ACTIVE)
                                .build());
        ReservationDtos.AdminCreate c = new ReservationDtos.AdminCreate();
        c.setSponsorshipId(pkg.getId());
        c.setOrganizationId(existing.getId());
        c.setCompany("Existing Cement");
        c.setContactName("Dawit");
        c.setEmail("dawit-" + System.nanoTime() + "@example.com");
        c.setSendEmail(false);
        AdminRow row = reservations.createManual(c, "admin");
        assertThat(row.getOrganizationId()).isEqualTo(existing.getId());
        assertThat(row.getOrganizationName()).isEqualTo("Existing Cement SC");
        assertThat(row.getInterestId()).isNotNull();
        ReservationDtos.OrganizationExpo expo = reservations.expoFor(existing.getId());
        assertThat(expo.getReservations()).extracting("reference").contains(row.getReference());
        assertThat(expo.getLeads()).hasSize(1);
        assertThat(expo.getLeads().get(0).getPackageName()).isEqualTo(pkg.getName());

        // The public lead form can pick the same organization instead of creating a duplicate.
        ExhibitionInterestRequest lead = new ExhibitionInterestRequest();
        lead.setEmail("sales-" + System.nanoTime() + "@example.com");
        lead.setInterestType("exhibitor");
        lead.setOrganizationType("SUPPLIER");
        lead.setSponsorshipId(pkg.getId());
        lead.setOrganizationId(existing.getId());
        ExhibitionInterestResponse res = interestService.register(lead);
        assertThat(res.getOrganizationId()).isEqualTo(existing.getId());
        assertThat(organizations.findByNameIgnoreCase("Existing Cement SC")).hasSize(1);
        org.springframework.data.domain.Page<AdminExhibitionInterestResponse> found =
                adminLeads.list(
                        org.springframework.data.domain.PageRequest.of(0, 10),
                        "existing cement",
                        "exhibitor");
        assertThat(found.getContent()).anyMatch(l -> l.getEmail().equals(lead.getEmail()));
        java.util.UUID leadId =
                found.getContent().stream()
                        .filter(l -> l.getEmail().equals(lead.getEmail()))
                        .findFirst()
                        .orElseThrow()
                        .getId();
        AdminExhibitionInterestResponse invited = adminLeads.inviteToReserve(leadId);
        assertThat(invited.getReserveInvitedAt()).isNotNull();
        assertThat(invited.getNudgeCount()).isEqualTo(1);
        assertThat(adminLeads.inviteToReserve(leadId).getNudgeCount()).isEqualTo(2);
        BrandedMail invite =
                reservationMail.reserveInvite(leadRepository.findById(leadId).orElseThrow());
        assertThat(invite.getSubject())
                .isEqualTo(
                        "Reserve your place – Existing Cement SC: "
                                + pkg.getName()
                                        .replaceFirst("^Ethio Build Connect\\s*[—–-]\\s*", "")
                                + " – Ethio Build Connect Expo 2027");
        assertThat(invite.getCtaUrl())
                .contains("package=" + pkg.getId())
                .contains("org=" + existing.getId())
                .contains("company=Existing+Cement+SC");
        assertThat(
                        adminLeads.list(
                                org.springframework.data.domain.PageRequest.of(0, 10),
                                "zzz-nomatch",
                                null))
                .isEmpty();
    }

    @Test
    void rejectedOrganizationIsReopenedAsPendingByAPublicReservation() {
        String name = "Rejected Again " + System.nanoTime();
        Organization rejected =
                organizations.save(
                        Organization.builder()
                                .name(name)
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.REJECTED)
                                .build());
        Sponsorship pkg =
                packages.save(
                        Sponsorship.builder()
                                .name("IT Special " + System.nanoTime())
                                .type(Sponsorship.SponsorshipType.SILVER)
                                .basePrice(new BigDecimal("100000"))
                                .status(Sponsorship.SponsorshipStatus.ACTIVE)
                                .build());
        // The public picker offers the profile.
        assertThat(organizationService.lookup(name)).extracting("id").contains(rejected.getId());

        ReserveRequest req = new ReserveRequest();
        req.setSponsorshipId(pkg.getId());
        req.setCompany(name);
        req.setContactName("Sara");
        req.setEmail("sara-" + System.nanoTime() + "@example.com");
        req.setLocale("en");
        String reference = reservations.reserve(req).getReference();
        SponsorshipReservation r =
                reservationRepo.findByReferenceIgnoreCase(reference).orElseThrow();
        assertThat(r.getOrganization().getId()).isEqualTo(rejected.getId());
        assertThat(organizations.findById(rejected.getId()).orElseThrow().getStatus())
                .isEqualTo(Organization.OrganizationStatus.PENDING_APPROVAL);

        // Explicitly picking a suspended profile works the same way.
        Organization suspended =
                organizations.save(
                        Organization.builder()
                                .name("Suspended Co " + System.nanoTime())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.SUSPENDED)
                                .build());
        ReserveRequest explicit = new ReserveRequest();
        explicit.setSponsorshipId(pkg.getId());
        explicit.setCompany(suspended.getName());
        explicit.setContactName("Sara");
        explicit.setEmail("sara2-" + System.nanoTime() + "@example.com");
        explicit.setOrganizationId(suspended.getId());
        explicit.setLocale("en");
        reservations.reserve(explicit);
        assertThat(organizations.findById(suspended.getId()).orElseThrow().getStatus())
                .isEqualTo(Organization.OrganizationStatus.PENDING_APPROVAL);
    }

    @Test
    void oneOrganizationHoldsOneReservationAndUpdatesItInstead() {
        Sponsorship silver =
                packages.save(
                        Sponsorship.builder()
                                .name("IT Silver " + System.nanoTime())
                                .type(Sponsorship.SponsorshipType.SILVER)
                                .basePrice(new BigDecimal("250000"))
                                .status(Sponsorship.SponsorshipStatus.ACTIVE)
                                .build());
        Sponsorship gold =
                packages.save(
                        Sponsorship.builder()
                                .name("IT Gold " + System.nanoTime())
                                .type(Sponsorship.SponsorshipType.GOLD)
                                .basePrice(new BigDecimal("900000"))
                                .status(Sponsorship.SponsorshipStatus.ACTIVE)
                                .build());
        String email = "one-" + System.nanoTime() + "@example.com";
        ReserveRequest first = new ReserveRequest();
        first.setSponsorshipId(silver.getId());
        first.setCompany("Single Slot PLC");
        first.setContactName("Meron");
        first.setEmail(email);
        first.setLocale("en");
        String reference = reservations.reserve(first).getReference();

        // Same organization (matched by email), second request: refused with the existing
        // reference.
        ReserveRequest second = new ReserveRequest();
        second.setSponsorshipId(gold.getId());
        second.setCompany("Single Slot PLC");
        second.setContactName("Meron");
        second.setEmail(email);
        second.setLocale("en");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> reservations.reserve(second))
                .isInstanceOf(ExistingReservationException.class)
                .hasMessageContaining(reference);

        // The refused request's row is rolled back by the request transaction in production; this
        // test shares one transaction, so drop it by hand to mirror that.
        reservationRepo.findByEmailIgnoreCaseOrderByCreatedAtDesc(email).stream()
                .filter(x -> !x.getReference().equals(reference))
                .forEach(reservationRepo::delete);

        // The sponsor updates the existing one instead: package and contact change in place.
        second.setPhone("0911222333");
        ReservationDtos.Confirmation updated = reservations.updateOwn(reference, email, second);
        assertThat(updated.getReference()).isEqualTo(reference);
        assertThat(updated.getPackageName()).isEqualTo(gold.getName());
        assertThat(updated.getAmount()).isEqualByComparingTo("900000");
        SponsorshipReservation r =
                reservationRepo.findByReferenceIgnoreCase(reference).orElseThrow();
        assertThat(r.getPhone()).isEqualTo("0911222333");
        assertThat(reservationRepo.findByEmailIgnoreCaseOrderByCreatedAtDesc(email)).hasSize(1);

        // The public form can load it by the contact email, with the package and booths to edit.
        var open = reservations.openFor(email).orElseThrow();
        assertThat(open.getReference()).isEqualTo(reference);
        assertThat(open.getSponsorshipId()).isEqualTo(gold.getId());
        assertThat(open.isEditable()).isTrue();
        assertThat(reservations.openFor("nobody-" + System.nanoTime() + "@example.com")).isEmpty();

        // A stranger with the right reference but the wrong email gets nothing.
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> reservations.updateOwn(reference, "other@example.com", second))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void splitsContactNames() {
        assertThat(ExhibitorProvisioningService.splitName("Hana Bekele Alemu"))
                .containsExactly("Hana", "Bekele Alemu");
        assertThat(ExhibitorProvisioningService.splitName("Hana")).containsExactly("Hana", "-");
        assertThat(ExhibitorProvisioningService.splitName(" "))
                .containsExactly("Exhibitor", "Contact");
    }
}
