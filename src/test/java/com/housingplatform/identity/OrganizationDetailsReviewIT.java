package com.housingplatform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationDetailsChange;
import com.housingplatform.identity.domain.OrganizationDocumentReviewStatus;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.OrganizationRequest;
import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.identity.repository.OrganizationDetailsChangeRepository;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.security.PortalScope;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * A company changes every detail it has; what the admins vouch for (its name, kind, registration
 * numbers and documents) goes back to review, is kept with what it was, and the admins are told.
 */
@RecordApplicationEvents
class OrganizationDetailsReviewIT extends BaseIntegrationTest {

    @Autowired OrganizationService service;
    @Autowired OrganizationRepository organizations;
    @Autowired OrganizationDetailsChangeRepository changes;
    @Autowired UserRepository users;
    @Autowired MediaStorageService storage;
    @Autowired ApplicationEvents published;

    private String uploaded;

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        if (uploaded != null) {
            try {
                storage.deleteByUrl(uploaded);
            } catch (RuntimeException ignored) {
                // the test's own file
            }
        }
    }

    private User signIn(User.UserRole role, String scope) {
        User u =
                users.saveAndFlush(
                        User.builder()
                                .email("det-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Det")
                                .lastName("Tester")
                                .status(User.UserStatus.ACTIVE)
                                .emailVerified(true)
                                .roles(new HashSet<>(Set.of(role)))
                                .build());
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(u.getId().toString())
                        .claim("scope", scope)
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(600))
                        .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        return u;
    }

    /** A company not approved yet, so its TIN is its own to write, with every review approved. */
    private Organization company(User owner) {
        return organizations.saveAndFlush(
                Organization.builder()
                        .name("Details Co " + System.nanoTime())
                        .type(Organization.OrganizationType.SUPPLIER)
                        .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                        .primaryContact(owner)
                        .registrationNumber("REG-" + System.nanoTime())
                        .vatNumber("VAT-1")
                        .licenseNumber("LIC-1")
                        .businessRegistrationReviewStatus(OrganizationDocumentReviewStatus.APPROVED)
                        .licenseReviewStatus(OrganizationDocumentReviewStatus.APPROVED)
                        .vatRegistrationReviewStatus(OrganizationDocumentReviewStatus.APPROVED)
                        .build());
    }

    private static OrganizationRequest request(Organization o) {
        OrganizationRequest r = new OrganizationRequest();
        r.setName(o.getName());
        r.setType(o.getType());
        return r;
    }

    @Test
    void aCompanyChangesItsRegistrationDetailsAndTheyGoBackToReview() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner);
        String newReg = "REG-NEW-" + System.nanoTime();

        OrganizationRequest r = request(org);
        r.setRegistrationNumber(newReg);
        r.setVatNumber("VAT-2");
        r.setCountry("Ethiopia");
        r.setTwitterUrl("https://x.com/detailsco");
        OrganizationResponse saved = service.updateOrganization(org.getId(), r);

        assertThat(saved.getRegistrationNumber()).isEqualTo(newReg);
        assertThat(saved.getCountry()).isEqualTo("Ethiopia");
        Organization after = organizations.findById(org.getId()).orElseThrow();
        assertThat(after.getBusinessRegistrationReviewStatus())
                .isEqualTo(OrganizationDocumentReviewStatus.PENDING);
        assertThat(after.getVatRegistrationReviewStatus())
                .isEqualTo(OrganizationDocumentReviewStatus.PENDING);
        assertThat(after.getLicenseReviewStatus())
                .as("what did not change keeps its approval")
                .isEqualTo(OrganizationDocumentReviewStatus.APPROVED);

        OrganizationDetailsChange kept =
                changes.findByOrganizationIdOrderByCreatedAtDesc(org.getId()).get(0);
        assertThat(kept.getChangedFields()).isEqualTo("registrationNumber, vatNumber");
        assertThat(kept.getPreviousValues()).contains("VAT-1");
        assertThat(kept.getNewValues()).contains("VAT-2");
        assertThat(kept.getChangedByUserId()).isEqualTo(owner.getId());
        assertThat(published.stream(AdminAlert.class))
                .filteredOn(a -> kept.getId().equals(a.targetId()))
                .singleElement()
                .satisfies(a -> assertThat(a.actionPath()).isEqualTo("/admin/organizations"));

        // Saving again with nothing reviewed changed asks nobody for anything.
        OrganizationRequest again = request(org);
        again.setRegistrationNumber(newReg);
        again.setCity("Adama");
        service.updateOrganization(org.getId(), again);
        assertThat(changes.findByOrganizationIdOrderByCreatedAtDesc(org.getId())).hasSize(1);
    }

    @Test
    void aRegistrationNumberAnotherCompanyHoldsIsRefused() {
        Organization first = company(signIn(User.UserRole.REALTOR, "realtor"));
        Organization second = company(signIn(User.UserRole.REALTOR, "realtor"));
        OrganizationRequest r = request(second);
        r.setRegistrationNumber(first.getRegistrationNumber());
        assertThatThrownBy(() -> service.updateOrganization(second.getId(), r))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("registration number");
    }

    @Test
    void aCompanysNewDocumentWaitsForReviewAndAnAdminsEditDoesNot() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner);

        OrganizationResponse withDoc =
                service.uploadOrganizationDocument(
                        org.getId(),
                        "LICENSE",
                        new MockMultipartFile(
                                "file", "licence.pdf", "application/pdf", "%PDF-1.4".getBytes()));
        uploaded = withDoc.getLicense();
        assertThat(organizations.findById(org.getId()).orElseThrow().getLicenseReviewStatus())
                .isEqualTo(OrganizationDocumentReviewStatus.PENDING);
        assertThat(changes.findByOrganizationIdOrderByCreatedAtDesc(org.getId()))
                .singleElement()
                .satisfies(c -> assertThat(c.getChangedFields()).isEqualTo("license"));

        // An admin's own correction is not sent back to the admins.
        signIn(User.UserRole.ADMIN, PortalScope.ADMIN);
        OrganizationRequest r = request(org);
        r.setVatNumber("VAT-9");
        service.updateOrganization(org.getId(), r);
        Organization after = organizations.findById(org.getId()).orElseThrow();
        assertThat(after.getVatNumber()).isEqualTo("VAT-9");
        assertThat(after.getVatRegistrationReviewStatus())
                .isEqualTo(OrganizationDocumentReviewStatus.APPROVED);
        assertThat(changes.findByOrganizationIdOrderByCreatedAtDesc(org.getId())).hasSize(1);
    }
}
