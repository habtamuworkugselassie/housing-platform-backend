package com.housingplatform.shared.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The lists a portal shows as a table, asked the way the website's one table asks: a search, a
 * filter on a field, a sort, a page. The server answers for the whole list and says what it can
 * filter and sort by.
 */
@AutoConfigureMockMvc
class PortalTableListIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired JwtTokenProvider jwt;

    private User user(String first, User.UserRole role) {
        return users.saveAndFlush(
                User.builder()
                        .email(first.toLowerCase() + System.nanoTime() + "@example.com")
                        .passwordHash("$2a$10$hash")
                        .firstName(first)
                        .lastName("Tabletest")
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .roles(new HashSet<>(Set.of(role)))
                        .build());
    }

    private String adminToken() {
        User admin = user("Admin", User.UserRole.ADMIN);
        return "Bearer "
                + jwt.generateToken(
                        admin.getId(),
                        admin.getEmail(),
                        List.of(PortalScope.ADMIN),
                        List.of("ADMIN"));
    }

    @Test
    void theUsersListIsSearchedFilteredAndSortedOverTheWholeList() throws Exception {
        String token = adminToken();
        user("Zufan", User.UserRole.BUYER);
        user("Abel", User.UserRole.BUYER);

        mockMvc.perform(
                        get("/api/v1/users")
                                .header("Authorization", token)
                                .param("lastName", "tabletest")
                                .param("firstName", "zuf")
                                .param("sort", "firstName,asc")
                                .param("page", "0")
                                .param("size", "25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].firstName").value("Zufan"))
                // What the table may offer; a password is never one of them.
                .andExpect(jsonPath("$.tableFields.email").value("text"))
                .andExpect(jsonPath("$.tableFields.createdAt").value("date"))
                .andExpect(jsonPath("$.tableFields.passwordHash").doesNotExist())
                // The roles a user can hold, for the table's Role filter.
                .andExpect(jsonPath("$.tableFields.role").isArray());

        mockMvc.perform(
                        get("/api/v1/users")
                                .header("Authorization", token)
                                .param("lastName", "tabletest")
                                .param("sort", "firstName,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].firstName").value("Zufan"));

        // A sort by something that is not a field is ignored, not an error.
        mockMvc.perform(
                        get("/api/v1/users")
                                .header("Authorization", token)
                                .param("sort", "nothing,asc"))
                .andExpect(status().isOk());
    }

    @Test
    void anAdminReadsEveryLoanApplicationAndNoOneElseDoes() throws Exception {
        mockMvc.perform(get("/api/v1/loan-applications").header("Authorization", adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.tableFields.status").isArray());

        User buyer = user("Buyer", User.UserRole.BUYER);
        String buyerToken =
                "Bearer "
                        + jwt.generateToken(
                                buyer.getId(),
                                buyer.getEmail(),
                                List.of(PortalScope.BUYER),
                                List.of("BUYER"));
        mockMvc.perform(get("/api/v1/loan-applications").header("Authorization", buyerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/loan-applications")).andExpect(status().isUnauthorized());
    }
}
