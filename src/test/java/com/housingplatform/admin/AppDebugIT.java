package com.housingplatform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.admin.dto.AppDebugDtos.Batch;
import com.housingplatform.admin.dto.AppDebugDtos.Item;
import com.housingplatform.admin.dto.AppDebugDtos.Receipt;
import com.housingplatform.admin.dto.AppDebugDtos.Row;
import com.housingplatform.admin.repository.AppFailureRepository;
import com.housingplatform.admin.service.AppDebugService;
import com.housingplatform.shared.service.DisplaySettingsService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The app's debugging: an admin switches it on, a phone then sends what failed in a batch, and the
 * admin reads it. Off, nothing a phone sends is kept.
 */
@AutoConfigureMockMvc
class AppDebugIT extends BaseIntegrationTest {

    @Autowired AppDebugService debug;
    @Autowired AppFailureRepository failures;
    @Autowired DisplaySettingsService displaySettings;
    @Autowired MockMvc mvc;

    private static Batch batch(String install, Item... items) {
        return new Batch(
                "1.3.0-alpha.57", "57", "android", "14 (SDK 34)", "am", install, List.of(items));
    }

    private static Item timedOut(String path) {
        return new Item(
                LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1),
                "request",
                "GET",
                path,
                null,
                15000,
                "The server did not answer in time",
                null);
    }

    @Test
    void offNothingIsKeptAndThePhoneIsToldSo() {
        debug.switchTo(false);
        long before = failures.count();

        Receipt receipt = debug.receive(batch("install-off", timedOut("/properties")));

        assertThat(receipt.on()).isFalse();
        assertThat(receipt.kept()).isZero();
        assertThat(failures.count()).isEqualTo(before);
        assertThat(displaySettings.getDisplaySettings().isAppDebug()).isFalse();
    }

    @Test
    void onABatchIsKeptAndAnAdminFindsItByThePhoneOrTheAddress() {
        debug.switchTo(true);
        String install = "install-" + UUID.randomUUID();

        Receipt receipt =
                debug.receive(
                        batch(
                                install,
                                timedOut("/properties"),
                                new Item(
                                        null,
                                        "app",
                                        null,
                                        null,
                                        null,
                                        null,
                                        "Null check",
                                        "#0 main")));

        assertThat(receipt.on()).isTrue();
        assertThat(receipt.kept()).isEqualTo(2);
        assertThat(displaySettings.getDisplaySettings().isAppDebug()).isTrue();

        List<Row> mine =
                debug.failures(install.toUpperCase(), null, PageRequest.of(0, 10)).getContent();
        assertThat(mine).hasSize(2);
        assertThat(mine)
                .allMatch(
                        r -> "1.3.0-alpha.57".equals(r.appVersion()) && "57".equals(r.appBuild()));

        List<Row> requests = debug.failures(install, "request", PageRequest.of(0, 10)).getContent();
        assertThat(requests).hasSize(1);
        assertThat(requests.get(0).path()).isEqualTo("/properties");
        assertThat(requests.get(0).durationMs()).isEqualTo(15000);
        // A failure with no time of its own is taken as received now.
        Row app = debug.failures(install, "APP", PageRequest.of(0, 10)).getContent().get(0);
        assertThat(app.occurredAt()).isNotNull();
        assertThat(app.detail()).isEqualTo("#0 main");
    }

    @Test
    void textLongerThanTheColumnIsCutNotRefused() {
        debug.switchTo(true);
        String install = "install-" + UUID.randomUUID();
        Item huge =
                new Item(
                        null,
                        "request",
                        "GET",
                        "/" + "p".repeat(900),
                        500,
                        12,
                        "m".repeat(5000),
                        "d".repeat(20000));

        assertThat(debug.receive(batch(install, huge)).kept()).isEqualTo(1);

        Row row = debug.failures(install, null, PageRequest.of(0, 10)).getContent().get(0);
        assertThat(row.path()).hasSize(512);
        assertThat(row.message()).hasSize(2000);
        assertThat(row.detail()).hasSize(8000);
    }

    @Test
    void clearingRemovesEveryReport() {
        debug.switchTo(true);
        debug.receive(batch("install-clear", timedOut("/buildings")));

        assertThat(debug.clear().failures()).isZero();
    }

    @Test
    void aPhoneSendsWithNoSignInAndOnlyAnAdminReadsOrSwitches() throws Exception {
        debug.switchTo(true);
        String body =
                """
                {"appVersion":"1.3.0.57","appBuild":"57","platform":"android","installId":"install-http",
                 "failures":[{"occurredAt":"2026-12-23T12:00:00Z","kind":"REQUEST","method":"GET",
                              "path":"/properties","status":502,"durationMs":830,"message":"Bad gateway"}]}
                """;

        mvc.perform(
                        post("/api/v1/public/app-failures")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.on").value(true))
                .andExpect(jsonPath("$.kept").value(1));
        mvc.perform(get("/api/v1/public/display-settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appDebug").value(true));

        mvc.perform(get("/api/v1/admin/app-debug")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/app-debug/failures")).andExpect(status().isUnauthorized());
        mvc.perform(
                        put("/api/v1/admin/app-debug")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"on\":false}"))
                .andExpect(status().isUnauthorized());
    }
}
