package com.housingplatform.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A company's reviews are public, like a property's: a visitor or a buyer reading the company page
 * must not get 401. Writing one needs a signed-in account.
 */
@AutoConfigureMockMvc
class OrganizationReviewAccessIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired JwtTokenProvider jwt;

    @Test
    void anyoneCanReadACompanysReviewsButOnlyASignedInAccountCanWriteOne() throws Exception {
        Organization org =
                organizations.save(
                        Organization.builder()
                                .name("Review Co " + System.nanoTime())
                                .type(Organization.OrganizationType.CONTRACTOR)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        String path = "/api/v1/organizations/" + org.getId() + "/reviews";

        assertThat(mockMvc.perform(get(path)).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(
                        mockMvc.perform(
                                        post(path)
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content("{\"rating\":5,\"comment\":\"Good\"}"))
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(401);
    }

    private User user(String first, String last) {
        return users.saveAndFlush(
                User.builder()
                        .email(first.toLowerCase() + System.nanoTime() + "@example.com")
                        .passwordHash("$2a$10$hash")
                        .firstName(first)
                        .lastName(last)
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .roles(new HashSet<>(Set.of(User.UserRole.BUYER)))
                        .build());
    }

    @Test
    void aReviewCarriesTheNameOfWhoeverIsSignedInWhateverIdIsSentWithIt() throws Exception {
        Organization org =
                organizations.save(
                        Organization.builder()
                                .name("Review Co " + System.nanoTime())
                                .type(Organization.OrganizationType.CONTRACTOR)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        User writer = user("Ante", "Zeleke");
        User other = user("Someone", "Else");
        String token =
                jwt.generateToken(
                        writer.getId(),
                        writer.getEmail(),
                        List.of(PortalScope.BUYER),
                        List.of("BUYER"));
        String path = "/api/v1/organizations/" + org.getId() + "/reviews";

        // The mobile app sends no id with a review: it used to be saved as "Anonymous".
        mockMvc.perform(
                        post(path)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"rating\":5,\"comment\":\"it is so cool\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value("Ante Zeleke"));

        // A review cannot be written in someone else's name.
        mockMvc.perform(
                        post(path)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"rating\":1,\"comment\":\"Bad\",\"userId\":\""
                                                + other.getId()
                                                + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value("Ante Zeleke"));
    }
}
