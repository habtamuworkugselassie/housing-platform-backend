package com.housingplatform.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.OrganizationPhoneDto;
import com.housingplatform.identity.dto.OrganizationRequest;
import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * A company registered by its own staff ("Register your company") is theirs to manage: the person
 * who registers it becomes its primary contact, whatever kind of company it is, when their account
 * is the portal that kind of company uses. Contractors, consultants, insurers, media companies and
 * developers used to be left unlinked.
 */
@org.springframework.test.context.event.RecordApplicationEvents
class CompanySelfRegistrationIT extends BaseIntegrationTest {

    @Autowired org.springframework.test.context.event.ApplicationEvents published;

    @Autowired OrganizationService organizationService;
    @Autowired UserRepository users;
    @Autowired OrganizationRepository organizations;
    @Autowired EntityManager em;

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @org.junit.jupiter.api.Test
    void aCompanyKeepsItsTelegramContact() {
        signedIn(User.UserRole.SUPPLIER);
        OrganizationRequest r = request(Organization.OrganizationType.SUPPLIER);
        r.setTelegramUrl("https://t.me/dreamteamtrading");

        OrganizationResponse created = organizationService.createOrganization(r);
        assertThat(created.getTelegramUrl()).isEqualTo("https://t.me/dreamteamtrading");

        em.flush();
        em.clear();
        assertThat(
                        organizations
                                .findById(created.getId())
                                .orElseThrow()
                                .getContact()
                                .getTelegramUrl())
                .isEqualTo("https://t.me/dreamteamtrading");
    }

    @ParameterizedTest
    @EnumSource(
            value = Organization.OrganizationType.class,
            names = {
                "BANK",
                "SUPPLIER",
                "CONTRACTOR",
                "DEVELOPER",
                "INSURANCE",
                "CONSULTANT_ARCHITECT",
                "FINISHING_CONTRACTOR",
                "MEDIA_COMPANY"
            })
    void theRegisteringPersonManagesTheirCompany(Organization.OrganizationType type) {
        User.UserRole role =
                type == Organization.OrganizationType.BANK
                        ? User.UserRole.BANKER
                        : User.UserRole.SUPPLIER;
        User me = signedIn(role);

        OrganizationResponse created = organizationService.createOrganization(request(type));
        em.flush();
        em.clear();

        // The admins are told a company waits for approval, and who registered it.
        assertThat(published.stream(com.housingplatform.shared.dto.AdminAlert.class))
                .singleElement()
                .satisfies(
                        alert -> {
                            assertThat(alert.actionPath()).isEqualTo("/admin/organizations");
                            assertThat(alert.targetType()).isEqualTo("Organization");
                            assertThat(alert.targetId()).isEqualTo(created.getId());
                            assertThat(alert.actorUserId()).isEqualTo(me.getId());
                        });

        assertThat(users.findById(me.getId()).orElseThrow().getOrganization().getId())
                .isEqualTo(created.getId());
        assertThat(organizations.findById(created.getId()).orElseThrow().getPrimaryContact())
                .extracting(User::getId)
                .isEqualTo(me.getId());
    }

    @ParameterizedTest
    @EnumSource(
            value = Organization.OrganizationType.class,
            names = {"BANK", "CONTRACTOR"})
    void aBuyerAccountIsNotMadeTheContactOfACompany(Organization.OrganizationType type) {
        User me = signedIn(User.UserRole.BUYER);

        OrganizationResponse created = organizationService.createOrganization(request(type));
        em.flush();
        em.clear();

        assertThat(users.findById(me.getId()).orElseThrow().getOrganization()).isNull();
        assertThat(organizations.findById(created.getId()).orElseThrow().getPrimaryContact())
                .isNull();
    }

    private User signedIn(User.UserRole role) {
        User u =
                users.saveAndFlush(
                        User.builder()
                                .email("self-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Self")
                                .lastName("Registered")
                                .status(User.UserStatus.ACTIVE)
                                .emailVerified(true)
                                .roles(new java.util.HashSet<>(Set.of(role)))
                                .build());
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(u.getId().toString())
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(600))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        return u;
    }

    private static OrganizationRequest request(Organization.OrganizationType type) {
        OrganizationRequest r = new OrganizationRequest();
        r.setName("Self Registered " + type + " " + UUID.randomUUID());
        r.setType(type);
        r.setEmail("company-" + UUID.randomUUID() + "@example.com");
        r.setCity("Addis Ababa");
        r.setCountry("Ethiopia");
        r.setPhoneNumbers(
                List.of(
                        OrganizationPhoneDto.builder()
                                .countryCode("+251")
                                .number("911000111")
                                .build()));
        return r;
    }
}
