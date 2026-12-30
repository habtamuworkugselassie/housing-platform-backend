package com.housingplatform.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationJoinRequest;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.ChooseRoleRequest;
import com.housingplatform.identity.repository.OrganizationJoinRequestRepository;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.exception.BusinessException;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * A company admin approving, declining, or seeing people who asked to join their company, and an
 * applicant withdrawing their own request.
 */
class CompanyJoinRequestIT extends BaseIntegrationTest {

    @Autowired AuthenticationService auth;
    @Autowired OrganizationJoinRequestService joinRequests;
    @Autowired UserRepository users;
    @Autowired OrganizationRepository organizations;
    @Autowired RealEstateAgentRepository agents;
    @Autowired OrganizationJoinRequestRepository requests;
    @Autowired EntityManager em;

    @Test
    void theCompanyAdminApprovesAndTheApplicantBecomesAnActiveAgent() {
        User admin = user();
        Organization company =
                approvedOrg(Organization.OrganizationType.REAL_ESTATE_COMPANY, admin);
        User applicant = buyer();

        signIn(applicant);
        auth.chooseWorkspaceRole(applicant.getId(), choose(User.UserRole.REALTOR, company.getId()));
        UUID requestId =
                requests.findByUserIdAndStatus(
                                applicant.getId(), OrganizationJoinRequest.Status.PENDING)
                        .orElseThrow()
                        .getId();

        signIn(admin);
        joinRequests.approve(requestId);
        em.flush();
        em.clear();

        assertThat(requests.findById(requestId).orElseThrow().getStatus())
                .isEqualTo(OrganizationJoinRequest.Status.APPROVED);
        assertThat(agents.findByUserId(applicant.getId()))
                .get()
                .satisfies(
                        a -> {
                            assertThat(a.getOrganizationId()).isEqualTo(company.getId());
                            assertThat(a.getStatus())
                                    .isEqualTo(
                                            com.housingplatform.identity.domain.RealEstateAgent
                                                    .AgentStatus.ACTIVE);
                            assertThat(a.getIsSuperAgent()).isFalse();
                        });
        assertThat(users.findById(applicant.getId()).orElseThrow().getOrganization().getId())
                .isEqualTo(company.getId());
    }

    @Test
    void theCompanyAdminDeclinesAndTheApplicantIsUnlinked() {
        User admin = user();
        Organization company = approvedOrg(Organization.OrganizationType.SUPPLIER, admin);
        User applicant = buyer();

        signIn(applicant);
        auth.chooseWorkspaceRole(
                applicant.getId(), choose(User.UserRole.SUPPLIER, company.getId()));
        UUID requestId =
                requests.findByUserIdAndStatus(
                                applicant.getId(), OrganizationJoinRequest.Status.PENDING)
                        .orElseThrow()
                        .getId();

        signIn(admin);
        joinRequests.reject(requestId, "Not on our team");
        em.flush();
        em.clear();

        assertThat(requests.findById(requestId).orElseThrow().getStatus())
                .isEqualTo(OrganizationJoinRequest.Status.REJECTED);
        User declined = users.findById(applicant.getId()).orElseThrow();
        assertThat(declined.getOrganization()).isNull();
        assertThat(declined.getRoles()).containsExactly(User.UserRole.BUYER);
        // The super admins' review list shows it.
        assertThat(joinRequests.listByStatus(OrganizationJoinRequest.Status.REJECTED))
                .extracting(r -> r.getId())
                .contains(requestId);

        // Back at the start of onboarding: they can ask another company.
        Organization other = approvedOrg(Organization.OrganizationType.SUPPLIER, user());
        signIn(applicant);
        auth.chooseWorkspaceRole(applicant.getId(), choose(User.UserRole.SUPPLIER, other.getId()));
        assertThat(
                        requests.findByUserIdAndStatus(
                                        applicant.getId(), OrganizationJoinRequest.Status.PENDING)
                                .orElseThrow()
                                .getOrganizationId())
                .isEqualTo(other.getId());
    }

    @Test
    void anotherCompanysUserCannotApprove() {
        User admin = user();
        Organization company = approvedOrg(Organization.OrganizationType.SUPPLIER, admin);
        User applicant = buyer();
        signIn(applicant);
        auth.chooseWorkspaceRole(
                applicant.getId(), choose(User.UserRole.SUPPLIER, company.getId()));
        UUID requestId =
                requests.findByUserIdAndStatus(
                                applicant.getId(), OrganizationJoinRequest.Status.PENDING)
                        .orElseThrow()
                        .getId();

        signIn(user()); // an unrelated signed-in user
        assertThatThrownBy(() -> joinRequests.approve(requestId))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void theApplicantWithdrawsTheirOwnRequestAndIsUnlinked() {
        User admin = user();
        Organization company = approvedOrg(Organization.OrganizationType.SUPPLIER, admin);
        User applicant = buyer();

        signIn(applicant);
        auth.chooseWorkspaceRole(
                applicant.getId(), choose(User.UserRole.SUPPLIER, company.getId()));
        UUID requestId =
                requests.findByUserIdAndStatus(
                                applicant.getId(), OrganizationJoinRequest.Status.PENDING)
                        .orElseThrow()
                        .getId();

        joinRequests.withdraw(requestId);
        em.flush();
        em.clear();

        assertThat(requests.findById(requestId).orElseThrow().getStatus())
                .isEqualTo(OrganizationJoinRequest.Status.WITHDRAWN);
        User withdrawn = users.findById(applicant.getId()).orElseThrow();
        assertThat(withdrawn.getOrganization()).isNull();
        assertThat(withdrawn.getRoles()).containsExactly(User.UserRole.BUYER);
    }

    private User buyer() {
        return users.saveAndFlush(
                baseUser().roles(new HashSet<>(Set.of(User.UserRole.BUYER))).build());
    }

    private User user() {
        return users.saveAndFlush(
                baseUser().roles(new HashSet<>(Set.of(User.UserRole.BUYER))).build());
    }

    private User.UserBuilder baseUser() {
        return User.builder()
                .email("join-" + UUID.randomUUID() + "@example.com")
                .passwordHash("x")
                .passwordSet(false)
                .firstName("New")
                .lastName("User")
                .status(User.UserStatus.ACTIVE)
                .emailVerified(true);
    }

    private Organization approvedOrg(Organization.OrganizationType type, User primaryContact) {
        return organizations.saveAndFlush(
                Organization.builder()
                        .name("Approved " + type + " " + System.nanoTime())
                        .type(type)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .primaryContact(primaryContact)
                        .build());
    }

    private void signIn(User u) {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(u.getId().toString())
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(600))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private static ChooseRoleRequest choose(User.UserRole role, UUID organizationId) {
        ChooseRoleRequest r = new ChooseRoleRequest();
        r.setRole(role);
        r.setOrganizationId(organizationId);
        return r;
    }
}
