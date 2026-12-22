package com.housingplatform.admin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import com.housingplatform.shared.seo.SeoService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** The Expo's dates are a setting: a super admin changes them and every reader follows. */
@AutoConfigureMockMvc
class ExpoDatesSettingIT extends BaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private SeoService seo;

    private String token(String... scopes) {
        return "Bearer "
                + jwtTokenProvider.generateToken(
                        UUID.randomUUID(),
                        "user@example.com",
                        List.of(scopes),
                        List.of("USER"),
                        UUID.randomUUID());
    }

    private static final String FEBRUARY =
            "{\"startDate\":\"2027-02-20\",\"endDate\":\"2027-02-24\"}";

    @Test
    void thePublicSettingsCarryTheDatesUntilSomeoneChangesThem() throws Exception {
        mockMvc.perform(get("/api/v1/public/display-settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expo.startDate").value("2027-01-09"))
                .andExpect(jsonPath("$.expo.endDate").value("2027-01-13"))
                .andExpect(jsonPath("$.expo.texts.expo_dates").value("9–13 January 2027"))
                .andExpect(
                        jsonPath("$.expo.texts.expo_ethiopian_dates_am")
                                .value("ጥር 01–05, 2019 ዓ.ም"));
    }

    @Test
    void aSuperAdminMovesTheExpoAndEveryReaderFollows() throws Exception {
        mockMvc.perform(
                        put("/api/v1/admin/display-settings/expo-dates")
                                .header(
                                        "Authorization",
                                        token(PortalScope.ADMIN, PortalScope.SUPER_ADMIN))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(FEBRUARY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expo.texts.expo_dates").value("20–24 February 2027"));

        mockMvc.perform(get("/api/v1/public/display-settings"))
                .andExpect(jsonPath("$.expo.startDate").value("2027-02-20"))
                .andExpect(
                        jsonPath("$.expo.texts.expo_ethiopian_dates")
                                .value("Yekatit 13–17, 2019 E.C."));
        assertThat(seo.resolve("register-visitor").orElseThrow().getDescription())
                .contains("20–24 February 2027")
                .doesNotContain("{{");
    }

    @Test
    void aPlainAdminCannotMoveTheExpo() throws Exception {
        mockMvc.perform(
                        put("/api/v1/admin/display-settings/expo-dates")
                                .header("Authorization", token(PortalScope.ADMIN))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(FEBRUARY))
                .andExpect(status().isForbidden());
    }

    @Test
    void anEndBeforeTheStartIsRefused() throws Exception {
        mockMvc.perform(
                        put("/api/v1/admin/display-settings/expo-dates")
                                .header(
                                        "Authorization",
                                        token(PortalScope.ADMIN, PortalScope.SUPER_ADMIN))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"startDate\":\"2027-02-24\",\"endDate\":\"2027-02-20\"}"))
                .andExpect(status().is4xxClientError());
    }
}
