package com.housingplatform.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.enquiry.service.ListingEnquiryMailService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationJoinRequest;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationJoinRequestRepository;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Over HTTP: a user waiting for a company to approve them may read and edit their own account, but
 * every other write is refused until the company approves.
 */
@AutoConfigureMockMvc
class PendingMembershipFilterIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtTokenProvider jwt;
    @Autowired UserRepository users;
    @Autowired OrganizationRepository organizations;
    @Autowired OrganizationJoinRequestRepository requests;
    @MockBean ListingEnquiryMailService mail; // the enquiry used as "any other write" mails no one

    @Test
    void aPendingUserReadsAndEditsTheirOwnAccountButWritesNothingElseUntilApproved()
            throws Exception {
        User admin = user(User.UserRole.SUPPLIER, null);
        Organization company =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Pending filter " + System.nanoTime())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .primaryContact(admin)
                                .build());
        User applicant = user(User.UserRole.SUPPLIER, company);
        OrganizationJoinRequest request =
                requests.saveAndFlush(
                        OrganizationJoinRequest.builder()
                                .user(applicant)
                                .organization(company)
                                .requestedRole(User.UserRole.SUPPLIER)
                                .build());
        String token = token(applicant, PortalScope.SUPPLIER);
        String enquiry =
                "{\"organizationId\":\""
                        + company.getId()
                        + "\",\"name\":\"Hana\",\"email\":\"hana@example.com\",\"message\":\"Hi\"}";

        // Reads pass; their own account can be edited.
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(
                        put("/api/v1/users/me")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"firstName\":\"Renamed\"}"))
                .andExpect(status().isOk());
        assertThat(users.findById(applicant.getId()).orElseThrow().getFirstName())
                .isEqualTo("Renamed");

        // Any other write is refused while pending.
        mockMvc.perform(
                        post("/api/v1/enquiries")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(enquiry))
                .andExpect(status().isForbidden());

        // The company admin approves: the same write goes through.
        mockMvc.perform(
                        post(
                                        "/api/v1/organizations/{org}/join-requests/{id}/approve",
                                        company.getId(),
                                        request.getId())
                                .header(
                                        "Authorization",
                                        "Bearer " + token(admin, PortalScope.SUPPLIER)))
                .andExpect(status().isOk());
        mockMvc.perform(
                        post("/api/v1/enquiries")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(enquiry))
                .andExpect(status().isCreated());
    }

    private User user(User.UserRole role, Organization org) {
        return users.saveAndFlush(
                User.builder()
                        .email("pending-" + UUID.randomUUID() + "@example.com")
                        .passwordHash("$2a$10$hash")
                        .firstName("Pending")
                        .lastName("Tester")
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .roles(new HashSet<>(Set.of(role)))
                        .organization(org)
                        .build());
    }

    private String token(User u, String scope) {
        return jwt.generateToken(u.getId(), u.getEmail(), List.of(scope), List.of("USER"));
    }
}
