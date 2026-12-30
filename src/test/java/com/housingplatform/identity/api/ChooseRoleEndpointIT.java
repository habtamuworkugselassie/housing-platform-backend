package com.housingplatform.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.enquiry.service.ListingEnquiryMailService;
import com.housingplatform.identity.domain.User;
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
 * Over HTTP, through the security chains: choose-role reads the signed-in user from the token. It
 * once matched no chain that reads tokens, so every call failed with "User ID not found in security
 * context" while the service-level test passed.
 */
@AutoConfigureMockMvc
class ChooseRoleEndpointIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtTokenProvider jwt;
    @Autowired UserRepository users;
    @MockBean ListingEnquiryMailService mail; // same context as the other MockMvc tests

    @Test
    void aSignedInBuyerChoosesARoleAndAVisitorIsRefused() throws Exception {
        User buyer =
                users.saveAndFlush(
                        User.builder()
                                .email("choose-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("$2a$10$hash")
                                .firstName("New")
                                .lastName("Buyer")
                                .status(User.UserStatus.ACTIVE)
                                .emailVerified(true)
                                .roles(new HashSet<>(Set.of(User.UserRole.BUYER)))
                                .build());
        String token =
                jwt.generateToken(
                        buyer.getId(),
                        buyer.getEmail(),
                        List.of(PortalScope.BUYER),
                        List.of("BUYER"));

        mockMvc.perform(
                        post("/api/v1/auth/choose-role")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"SUPPLIER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("SUPPLIER"));
        assertThat(users.findById(buyer.getId()).orElseThrow().getRoles())
                .containsExactly(User.UserRole.SUPPLIER);

        mockMvc.perform(
                        post("/api/v1/auth/choose-role")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"SUPPLIER\"}"))
                .andExpect(status().isUnauthorized());
    }
}
