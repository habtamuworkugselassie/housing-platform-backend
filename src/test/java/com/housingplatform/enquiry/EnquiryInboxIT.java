package com.housingplatform.enquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.enquiry.domain.ListingEnquiry;
import com.housingplatform.enquiry.repository.ListingEnquiryRepository;
import com.housingplatform.enquiry.service.ListingEnquiryMailService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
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
 * An enquiry reaches the company it was sent to in its workspace, not only by email; a signed-in
 * sender finds theirs again; and a company's reviews are listed for it.
 */
@AutoConfigureMockMvc
class EnquiryInboxIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired ListingEnquiryRepository enquiries;
    @Autowired JwtTokenProvider jwt;

    /** No email leaves a test. */
    @MockBean ListingEnquiryMailService mail;

    private Organization company(String name) {
        return organizations.saveAndFlush(
                Organization.builder()
                        .name(name + " " + System.nanoTime())
                        .type(Organization.OrganizationType.CONTRACTOR)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }

    private User user(String first, User.UserRole role, Organization org) {
        return users.saveAndFlush(
                User.builder()
                        .email(first.toLowerCase() + System.nanoTime() + "@example.com")
                        .passwordHash("$2a$10$hash")
                        .firstName(first)
                        .lastName("Tester")
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .roles(new HashSet<>(Set.of(role)))
                        .organization(org)
                        .build());
    }

    private String companyToken(User u, Organization org) {
        return jwt.generateToken(
                u.getId(),
                u.getEmail(),
                List.of(PortalScope.REALTOR),
                List.of("USER"),
                org.getId());
    }

    private String body(Organization org, String message) {
        return "{\"organizationId\":\""
                + org.getId()
                + "\",\"name\":\"Hana\",\"email\":\"hana@example.com\",\"message\":\""
                + message
                + "\"}";
    }

    @Test
    void theCompanySeesAndAnswersItsEnquiriesAndASignedInSenderFindsTheirsAgain() throws Exception {
        Organization merit = company("Merit");
        Organization other = company("Other");
        User seller = user("Seller", User.UserRole.REALTOR, merit);
        User rival = user("Rival", User.UserRole.REALTOR, other);
        User buyer = user("Buyer", User.UserRole.BUYER, null);
        String buyerToken =
                jwt.generateToken(
                        buyer.getId(),
                        buyer.getEmail(),
                        List.of(PortalScope.BUYER),
                        List.of("BUYER"));

        // A visitor needs no account; a signed-in sender's account is kept with the enquiry.
        mockMvc.perform(
                        post("/api/v1/enquiries")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(merit, "Do you build in Bole?")))
                .andExpect(status().isCreated());
        mockMvc.perform(
                        post("/api/v1/enquiries")
                                .header("Authorization", "Bearer " + buyerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(merit, "What is the price per square metre?")))
                .andExpect(status().isCreated());
        List<ListingEnquiry> saved =
                enquiries.findAll().stream()
                        .filter(e -> merit.getId().equals(e.getOrganization().getId()))
                        .toList();
        assertThat(saved)
                .extracting(ListingEnquiry::getUserId)
                .containsExactlyInAnyOrder(null, buyer.getId());

        // The company reads both in its workspace.
        mockMvc.perform(
                        get("/api/v1/enquiries/received")
                                .header("Authorization", "Bearer " + companyToken(seller, merit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));
        mockMvc.perform(
                        get("/api/v1/enquiries/received/count")
                                .header("Authorization", "Bearer " + companyToken(seller, merit)))
                .andExpect(jsonPath("$.newCount").value(2));
        // Another company sees none of them and cannot touch them.
        mockMvc.perform(
                        get("/api/v1/enquiries/received")
                                .header("Authorization", "Bearer " + companyToken(rival, other)))
                .andExpect(jsonPath("$.content.length()").value(0));
        UUID id = saved.get(0).getId();
        mockMvc.perform(
                        put("/api/v1/enquiries/received/" + id + "/status")
                                .header("Authorization", "Bearer " + companyToken(rival, other))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"CLOSED\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        put("/api/v1/enquiries/received/" + id + "/status")
                                .header("Authorization", "Bearer " + companyToken(seller, merit))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"CONTACTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONTACTED"));

        // The buyer finds the one they sent while signed in; a visitor has no list.
        mockMvc.perform(
                        get("/api/v1/enquiries/mine")
                                .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(
                        jsonPath("$.content[0].message")
                                .value("What is the price per square metre?"));
        mockMvc.perform(get("/api/v1/enquiries/mine")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/enquiries/received")).andExpect(status().isUnauthorized());
    }

    @Test
    void aCompanyReadsTheReviewsItReceived() throws Exception {
        Organization merit = company("Merit");
        User seller = user("Seller", User.UserRole.REALTOR, merit);
        User buyer = user("Buyer", User.UserRole.BUYER, null);
        String buyerToken =
                jwt.generateToken(
                        buyer.getId(),
                        buyer.getEmail(),
                        List.of(PortalScope.BUYER),
                        List.of("BUYER"));
        mockMvc.perform(
                        post("/api/v1/organizations/" + merit.getId() + "/reviews")
                                .header("Authorization", "Bearer " + buyerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"rating\":4,\"comment\":\"Finished on time\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(
                        get("/api/v1/reviews/mine")
                                .header("Authorization", "Bearer " + companyToken(seller, merit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].comment").value("Finished on time"))
                .andExpect(jsonPath("$[0].userName").value("Buyer Tester"));
        // An account with no company has nothing to read, and is not refused.
        mockMvc.perform(get("/api/v1/reviews/mine").header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
