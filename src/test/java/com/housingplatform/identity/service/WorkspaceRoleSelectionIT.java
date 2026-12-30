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
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * A new user who signed in with Google/Apple (a BUYER account) choosing their workspace role during
 * onboarding: a company role may join an existing approved company or be kept so a new company can
 * be registered next. The role is set only while the account has not yet joined a company, and
 * admin roles are refused.
 */
class WorkspaceRoleSelectionIT extends BaseIntegrationTest {

    @Autowired AuthenticationService auth;
    @Autowired UserRepository users;
    @Autowired OrganizationRepository organizations;
    @Autowired RealEstateAgentRepository agents;
    @Autowired OrganizationJoinRequestRepository joinRequests;
    @Autowired EntityManager em;

    @Test
    void aBuyerBecomesARealtorAndCanRegisterACompanyNext() {
        User me = buyer();

        auth.chooseWorkspaceRole(me.getId(), choose(User.UserRole.REALTOR, null));
        em.flush();
        em.clear();

        User after = users.findById(me.getId()).orElseThrow();
        assertThat(after.getRoles()).containsExactly(User.UserRole.REALTOR);
        assertThat(after.getOrganization()).isNull();
        assertThat(agents.existsByUserId(me.getId())).isFalse();
    }

    @Test
    void joiningAnExistingRealEstateCompanyRaisesAPendingRequestNotAnActiveAgent() {
        User me = buyer();
        Organization company = approvedOrg(Organization.OrganizationType.REAL_ESTATE_COMPANY);

        auth.chooseWorkspaceRole(me.getId(), choose(User.UserRole.REALTOR, company.getId()));
        em.flush();
        em.clear();

        User after = users.findById(me.getId()).orElseThrow();
        assertThat(after.getRoles()).containsExactly(User.UserRole.REALTOR);
        // Linked for reading, but not an active member yet.
        assertThat(after.getOrganization().getId()).isEqualTo(company.getId());
        assertThat(agents.existsByUserId(me.getId())).isFalse();
        assertThat(
                        joinRequests.findByUserIdAndStatus(
                                me.getId(), OrganizationJoinRequest.Status.PENDING))
                .get()
                .satisfies(
                        r -> {
                            assertThat(r.getOrganizationId()).isEqualTo(company.getId());
                            assertThat(r.getRequestedRole()).isEqualTo(User.UserRole.REALTOR);
                        });
    }

    @Test
    void joiningAnExistingSupplierRaisesAPendingRequest() {
        User me = buyer();
        Organization supplier = approvedOrg(Organization.OrganizationType.SUPPLIER);

        auth.chooseWorkspaceRole(me.getId(), choose(User.UserRole.SUPPLIER, supplier.getId()));
        em.flush();
        em.clear();

        assertThat(users.findById(me.getId()).orElseThrow().getOrganization().getId())
                .isEqualTo(supplier.getId());
        assertThat(
                        joinRequests.existsByUserIdAndStatus(
                                me.getId(), OrganizationJoinRequest.Status.PENDING))
                .isTrue();
    }

    @Test
    void anAdminRoleCannotBeSelfAssigned() {
        User me = buyer();
        assertThatThrownBy(
                        () ->
                                auth.chooseWorkspaceRole(
                                        me.getId(), choose(User.UserRole.ADMIN, null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void theRoleCannotBeChangedOnceTheAccountHasJoinedACompany() {
        User me =
                users.saveAndFlush(
                        baseUser().roles(new HashSet<>(Set.of(User.UserRole.REALTOR))).build());

        assertThatThrownBy(
                        () ->
                                auth.chooseWorkspaceRole(
                                        me.getId(), choose(User.UserRole.SUPPLIER, null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void joiningAnUnapprovedOrganizationIsRefused() {
        User me = buyer();
        Organization pending =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Pending Co " + System.nanoTime())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                                .build());

        assertThatThrownBy(
                        () ->
                                auth.chooseWorkspaceRole(
                                        me.getId(),
                                        choose(User.UserRole.SUPPLIER, pending.getId())))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void joiningAnOrganizationOfTheWrongTypeIsRefused() {
        User me = buyer();
        Organization bank = approvedOrg(Organization.OrganizationType.BANK);

        assertThatThrownBy(
                        () ->
                                auth.chooseWorkspaceRole(
                                        me.getId(), choose(User.UserRole.REALTOR, bank.getId())))
                .isInstanceOf(BusinessException.class);
    }

    private User buyer() {
        return users.saveAndFlush(
                baseUser().roles(new HashSet<>(Set.of(User.UserRole.BUYER))).build());
    }

    private User.UserBuilder baseUser() {
        return User.builder()
                .email("role-" + UUID.randomUUID() + "@example.com")
                .passwordHash("x")
                .passwordSet(false)
                .firstName("New")
                .lastName("User")
                .status(User.UserStatus.ACTIVE)
                .emailVerified(true);
    }

    private Organization approvedOrg(Organization.OrganizationType type) {
        return organizations.saveAndFlush(
                Organization.builder()
                        .name("Approved " + type + " " + System.nanoTime())
                        .type(type)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }

    private static ChooseRoleRequest choose(User.UserRole role, UUID organizationId) {
        ChooseRoleRequest r = new ChooseRoleRequest();
        r.setRole(role);
        r.setOrganizationId(organizationId);
        return r;
    }
}
