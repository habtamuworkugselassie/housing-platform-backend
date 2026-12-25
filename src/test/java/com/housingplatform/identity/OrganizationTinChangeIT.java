package com.housingplatform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.admin.dto.EtradeBusinessDetails;
import com.housingplatform.admin.service.EtradeServiceClient;
import com.housingplatform.admin.service.EtradeUnavailableException;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationDocumentReviewStatus;
import com.housingplatform.identity.domain.OrganizationTinChange.EtradeOutcome;
import com.housingplatform.identity.domain.OrganizationTinChange.Status;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.EtradeDocumentsResponse;
import com.housingplatform.identity.dto.OrganizationRequest;
import com.housingplatform.identity.dto.TinChangeResponse;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.identity.service.OrganizationTinChangeService;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.security.PortalScope;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * A verified company's TIN: it cannot be typed over, a change is a request that keeps the active
 * TIN and what eTrade said, and only an admin's approval puts the new one in force and takes the
 * company's verification back to review.
 */
@RecordApplicationEvents
class OrganizationTinChangeIT extends BaseIntegrationTest {

    private static final String OLD_TIN = "0011111111";
    private static final String NEW_TIN = "0022222222";

    @Autowired OrganizationTinChangeService tinChanges;
    @Autowired OrganizationService organizationService;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired NotificationRepository notifications;
    @Autowired MediaStorageService storage;
    @Autowired ApplicationEvents published;
    @MockBean EtradeServiceClient etrade;

    private final List<String> files = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        files.forEach(
                url -> {
                    try {
                        storage.deleteByUrl(url);
                    } catch (RuntimeException ignored) {
                        // the test's own file; nothing depends on it
                    }
                });
    }

    private User signIn(User.UserRole role, String... scopes) {
        User u =
                users.saveAndFlush(
                        User.builder()
                                .email("tin-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Tin")
                                .lastName("Tester")
                                .status(User.UserStatus.ACTIVE)
                                .emailVerified(true)
                                .roles(new HashSet<>(Set.of(role)))
                                .build());
        signInAs(u, scopes);
        return u;
    }

    private void signInAs(User u, String... scopes) {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(u.getId().toString())
                        .claim("scope", String.join(" ", scopes))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(600))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    /** An approved company with a TIN and its certificate, owned by {@code owner}. */
    private Organization company(User owner, String name) {
        return organizations.saveAndFlush(
                Organization.builder()
                        .name(name)
                        .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .primaryContact(owner)
                        .tinNumber(OLD_TIN)
                        .tinRegistration("/api/v1/uploads/organizations/x/documents/old-tin.pdf")
                        .tinRegistrationReviewStatus(OrganizationDocumentReviewStatus.APPROVED)
                        .build());
    }

    private static EtradeBusinessDetails record(String tin, String name) {
        return EtradeBusinessDetails.builder()
                .tin(tin)
                .businessName(name)
                .businessNameAmharic("የንግድ ስም")
                .registrationNumber("AA/REG/1")
                .associates(List.of())
                .businesses(
                        List.of(
                                EtradeBusinessDetails.LicensedBusiness.builder()
                                        .tradeName(name)
                                        .licenseNumber("LIC/1")
                                        .licenseStatus(EtradeBusinessDetails.LicenseStatus.ACTIVE)
                                        .sectors(
                                                List.of(
                                                        new EtradeBusinessDetails.Sector(
                                                                68100, "Real estate")))
                                        .build()))
                .hasActiveLicense(true)
                .fetchedAt(Instant.now())
                .sourceUrl("https://etrade.gov.et/business-license-checker?tin=" + tin)
                .build();
    }

    @Test
    void aVerifiedCompanysTinIsNotTypedOverButAnUnverifiedOnesIs() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization verified = company(owner, "Locked Homes " + System.nanoTime());
        OrganizationRequest change = new OrganizationRequest();
        change.setTinNumber(NEW_TIN);

        assertThatThrownBy(() -> organizationService.updateOrganization(verified.getId(), change))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("TIN change request");
        assertThat(organizations.findById(verified.getId()).orElseThrow().getTinNumber())
                .isEqualTo(OLD_TIN);

        // The same TIN written with dashes is no change, and saves.
        change.setTinNumber("001-111-1111");
        organizationService.updateOrganization(verified.getId(), change);

        assertThat(tinChanges.status(verified.getId()).locked()).isTrue();
        assertThatThrownBy(() -> tinChanges.setTin(verified.getId(), NEW_TIN))
                .hasMessageContaining("TIN change request");

        // An account owns one company: the unverified one has its own.
        User other = signIn(User.UserRole.REALTOR, "realtor");
        Organization fresh =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Fresh Homes " + System.nanoTime())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                                .primaryContact(other)
                                .tinNumber(OLD_TIN)
                                .build());
        change.setTinNumber(NEW_TIN);
        organizationService.updateOrganization(fresh.getId(), change);
        assertThat(organizations.findById(fresh.getId()).orElseThrow().getTinNumber())
                .isEqualTo(NEW_TIN);
        // Its own TIN box takes ten digits only.
        assertThatThrownBy(() -> tinChanges.setTin(fresh.getId(), "12-34"))
                .hasMessageContaining("10 digits");
        assertThat(tinChanges.setTin(fresh.getId(), "003 333 3333").tin()).isEqualTo("0033333333");
    }

    @Test
    void aRequestKeepsTheActiveTinStoresWhatEtradeSaidAndTellsTheAdmins() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner, "Snapshot Homes " + System.nanoTime());
        when(etrade.findBusiness(eq(NEW_TIN), anyBoolean()))
                .thenReturn(Optional.of(record(NEW_TIN, org.getName())));

        assertThatThrownBy(() -> tinChanges.request(org.getId(), "123", "typo"))
                .hasMessageContaining("10 digits");
        assertThatThrownBy(() -> tinChanges.request(org.getId(), OLD_TIN, "same"))
                .hasMessageContaining("already");
        assertThatThrownBy(() -> tinChanges.request(org.getId(), NEW_TIN, " "))
                .hasMessageContaining("why");

        TinChangeResponse asked = tinChanges.request(org.getId(), "002-222-2222", "We merged");

        assertThat(asked.status()).isEqualTo(Status.PENDING);
        assertThat(asked.currentTin()).isEqualTo(OLD_TIN);
        assertThat(asked.requestedTin()).isEqualTo(NEW_TIN);
        assertThat(asked.etradeOutcome()).isEqualTo(EtradeOutcome.FOUND);
        assertThat(asked.etradeNameMatches()).isTrue();
        assertThat(organizations.findById(org.getId()).orElseThrow().getTinNumber())
                .as("the active TIN stays until an admin approves")
                .isEqualTo(OLD_TIN);
        assertThat(published.stream(AdminAlert.class))
                .filteredOn(a -> "OrganizationTinChange".equals(a.targetType()))
                .singleElement()
                .satisfies(
                        a -> {
                            assertThat(a.targetId()).isEqualTo(asked.id());
                            assertThat(a.actionPath()).isEqualTo("/admin/organization-tin-changes");
                        });
        assertThatThrownBy(() -> tinChanges.request(org.getId(), "0033333333", "again"))
                .hasMessageContaining("already waits");

        signIn(User.UserRole.ADMIN, PortalScope.ADMIN);
        TinChangeResponse read = tinChanges.adminGet(asked.id());
        assertThat(read.etradeSnapshot().get("registrationNumber").asText()).isEqualTo("AA/REG/1");
        assertThat(read.requestedByName()).isEqualTo("Tin Tester");
        assertThat(tinChanges.countWaiting()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void eTradeBeingDownDoesNotStopTheRequest() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner, "Offline Homes " + System.nanoTime());
        when(etrade.findBusiness(eq(NEW_TIN), anyBoolean()))
                .thenThrow(new EtradeUnavailableException("eTrade could not be reached"));

        TinChangeResponse asked = tinChanges.request(org.getId(), NEW_TIN, "New registration");
        assertThat(asked.status()).isEqualTo(Status.PENDING);
        assertThat(asked.etradeOutcome()).isEqualTo(EtradeOutcome.UNAVAILABLE);

        // An admin asks again once it is back; no record under the TIN is said as such.
        signIn(User.UserRole.ADMIN, PortalScope.ADMIN);
        reset(etrade);
        when(etrade.findBusiness(eq(NEW_TIN), anyBoolean())).thenReturn(Optional.empty());
        assertThat(tinChanges.recheck(asked.id()).etradeOutcome())
                .isEqualTo(EtradeOutcome.NOT_FOUND);
    }

    @Test
    void approvalPutsTheTinInForceAndTakesTheVerificationBackToReview() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner, "Approved Homes " + System.nanoTime());
        when(etrade.findBusiness(eq(NEW_TIN), anyBoolean()))
                .thenReturn(Optional.of(record(NEW_TIN, "Somebody Else PLC")));
        TinChangeResponse asked = tinChanges.request(org.getId(), NEW_TIN, "Corrected");
        assertThat(asked.etradeNameMatches()).isFalse();

        signIn(User.UserRole.ADMIN, PortalScope.ADMIN);
        TinChangeResponse done = tinChanges.approve(asked.id(), "Seen the new certificate");

        assertThat(done.status()).isEqualTo(Status.APPROVED);
        assertThat(done.reviewedByName()).isEqualTo("Tin Tester");
        Organization after = organizations.findById(org.getId()).orElseThrow();
        assertThat(after.getTinNumber()).isEqualTo(NEW_TIN);
        assertThat(after.getTinRegistration())
                .as("the old TIN's certificate is set aside")
                .isNull();
        assertThat(after.getTinRegistrationReviewStatus())
                .isEqualTo(OrganizationDocumentReviewStatus.PENDING);
        assertThat(notifications.findAll())
                .filteredOn(n -> asked.id().equals(n.getTargetId()))
                .singleElement()
                .satisfies(n -> assertThat(n.getUserId()).isEqualTo(owner.getId()));
        assertThatThrownBy(() -> tinChanges.approve(asked.id(), null))
                .hasMessageContaining("already decided");
    }

    @Test
    void aRefusalNeedsAReasonAndLeavesEverythingAsItWas() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner, "Refused Homes " + System.nanoTime());
        when(etrade.findBusiness(eq(NEW_TIN), anyBoolean())).thenReturn(Optional.empty());
        TinChangeResponse asked = tinChanges.request(org.getId(), NEW_TIN, "Please");

        signIn(User.UserRole.ADMIN, PortalScope.ADMIN);
        assertThatThrownBy(() -> tinChanges.reject(asked.id(), ""))
                .isInstanceOf(BusinessException.class);
        assertThat(tinChanges.reject(asked.id(), "eTrade has no such TIN").status())
                .isEqualTo(Status.REJECTED);

        Organization after = organizations.findById(org.getId()).orElseThrow();
        assertThat(after.getTinNumber()).isEqualTo(OLD_TIN);
        assertThat(after.getTinRegistrationReviewStatus())
                .isEqualTo(OrganizationDocumentReviewStatus.APPROVED);

        // The company may ask again, and withdraw what still waits.
        signInAs(owner, "realtor");
        TinChangeResponse again = tinChanges.request(org.getId(), NEW_TIN, "Now registered");
        assertThat(tinChanges.cancel(org.getId(), again.id()).status()).isEqualTo(Status.CANCELLED);
        assertThat(tinChanges.status(org.getId()).history()).hasSize(2);
        assertThat(tinChanges.status(org.getId()).pending()).isNull();
    }

    @Test
    void someoneElseCannotAskForACompanysTinToChange() {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner, "Guarded Homes " + System.nanoTime());
        signIn(User.UserRole.REALTOR, "realtor");
        assertThatThrownBy(() -> tinChanges.request(org.getId(), NEW_TIN, "Mine now"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("own account");
    }

    @Test
    void theEtradeRecordBecomesTheDocumentsTheCompanyLacksAndNeverReplacesAnUpload()
            throws Exception {
        User owner = signIn(User.UserRole.REALTOR, "realtor");
        Organization org = company(owner, "Paper Homes " + System.nanoTime());
        org.setLicense("/api/v1/uploads/organizations/x/documents/own-licence.pdf");
        organizations.saveAndFlush(org);
        when(etrade.findBusiness(eq(OLD_TIN), anyBoolean()))
                .thenReturn(Optional.of(record(OLD_TIN, org.getName())));

        EtradeDocumentsResponse made = tinChanges.documentsFromEtrade(org.getId());

        assertThat(made.added()).containsExactly("BUSINESS_REGISTRATION");
        assertThat(made.notOnEtrade()).contains("TIN_REGISTRATION", "VAT_REGISTRATION");
        Organization after = organizations.findById(org.getId()).orElseThrow();
        files.add(after.getBusinessRegistration());
        assertThat(after.getLicense()).endsWith("own-licence.pdf");
        assertThat(after.getBusinessRegistrationReviewStatus())
                .isEqualTo(OrganizationDocumentReviewStatus.PENDING);
        assertThat(after.getBusinessRegistrationReviewComment()).contains("eTrade");
        byte[] pdf = Files.readAllBytes(storage.resolveUploadPath(after.getBusinessRegistration()));
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");

        // Under another name on eTrade: the company gets nothing written for it.
        Organization other =
                company(
                        signIn(User.UserRole.REALTOR, "realtor"),
                        "Other Homes " + System.nanoTime());
        when(etrade.findBusiness(eq(OLD_TIN), anyBoolean()))
                .thenReturn(Optional.of(record(OLD_TIN, "Somebody Else PLC")));
        assertThatThrownBy(() -> tinChanges.documentsFromEtrade(other.getId()))
                .hasMessageContaining("another name");
    }
}
