package com.housingplatform.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Over HTTP: an account that signs in with the shared starting password can do nothing but choose
 * its own; once it has, the same token works.
 */
@AutoConfigureMockMvc
class PasswordChangeRequiredFilterIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;

    @Value("${app.seed.default-password:Ethiobuildconnect@expo}")
    String starting;

    @Test
    void theStartingPasswordOpensOnlyThePasswordChange() throws Exception {
        String email = "starting-" + UUID.randomUUID() + "@example.com";
        users.saveAndFlush(
                User.builder()
                        .email(email)
                        .passwordHash(encoder.encode(starting))
                        .passwordSet(true)
                        .firstName("Seeded")
                        .lastName("Sponsor")
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .roles(new HashSet<>(Set.of(User.UserRole.SUPPLIER)))
                        .build());

        MvcResult signIn =
                mockMvc.perform(
                                post("/api/v1/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(login(email, starting)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.passwordChangeRequired").value(true))
                        .andReturn();
        String bearer =
                "Bearer "
                        + com.jayway.jsonpath.JsonPath.<String>read(
                                signIn.getResponse().getContentAsString(), "$.accessToken");

        // Its own account is readable, so the website can show the password form.
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", bearer))
                .andExpect(status().isOk());
        // Everything else is refused: a read, and a write to its own profile.
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", bearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(PasswordChangeRequiredFilter.CODE));
        mockMvc.perform(
                        put("/api/v1/users/me")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"firstName\":\"Renamed\"}"))
                .andExpect(status().isForbidden());

        // The starting password cannot be chosen again.
        mockMvc.perform(
                        post("/api/v1/users/me/password")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(change(starting, starting)))
                .andExpect(status().is4xxClientError());
        assertThat(users.findByEmail(email).orElseThrow().isMustChangePassword()).isTrue();

        // Its own password ends the hold, for the token it already has.
        mockMvc.perform(
                        post("/api/v1/users/me/password")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(change(starting, "MyOwn#Pass2027")))
                .andExpect(status().isOk());
        assertThat(users.findByEmail(email).orElseThrow().isMustChangePassword()).isFalse();
        mockMvc.perform(
                        put("/api/v1/users/me")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"firstName\":\"Renamed\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(login(email, "MyOwn#Pass2027")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordChangeRequired").value(false));
    }

    private static String login(String email, String password) {
        return "{\"username\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private static String change(String current, String next) {
        return "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}";
    }
}
