package com.housingplatform.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.shared.util.PlatformTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

class TimeJsonConfigTest {

    record Moment(LocalDateTime at, LocalDate day) {}

    private final ObjectMapper mapper = mapper();

    private static ObjectMapper mapper() {
        // As Spring Boot sets it up: dates are text, not arrays of numbers.
        Jackson2ObjectMapperBuilder builder =
                Jackson2ObjectMapperBuilder.json()
                        .featuresToDisable(
                                com.fasterxml.jackson.databind.SerializationFeature
                                        .WRITE_DATES_AS_TIMESTAMPS);
        new TimeJsonConfig().momentsCarryTheirZone().customize(builder);
        return builder.build();
    }

    @Test
    void aMomentLeavesMarkedAsUtcAndADateIsLeftAlone() throws Exception {
        String json =
                mapper.writeValueAsString(
                        new Moment(
                                LocalDateTime.of(2026, 12, 22, 16, 47, 38),
                                LocalDate.of(2027, 2, 20)));
        assertThat(json).contains("\"at\":\"2026-12-22T16:47:38Z\"");
        assertThat(json).contains("\"day\":\"2027-02-20\"");
    }

    @Test
    void aMomentComingInIsTurnedToUtcWhateverZoneItWasWrittenIn() throws Exception {
        // 19:47 in Addis Ababa is 16:47 UTC.
        assertThat(read("2026-12-22T19:47:38+03:00"))
                .isEqualTo(LocalDateTime.of(2026, 12, 22, 16, 47, 38));
        assertThat(read("2026-12-22T16:47:38.000Z"))
                .isEqualTo(LocalDateTime.of(2026, 12, 22, 16, 47, 38));
        // No zone: UTC, as it always was (an older app, something already stored).
        assertThat(read("2026-12-22T16:47:38"))
                .isEqualTo(LocalDateTime.of(2026, 12, 22, 16, 47, 38));
        assertThat(read("2026-12-22T16:47")).isEqualTo(LocalDateTime.of(2026, 12, 22, 16, 47));
    }

    @Test
    void whatTheServerWritesForAPersonIsAddisTime() {
        assertThat(PlatformTime.inAddis(LocalDateTime.of(2026, 12, 22, 22, 30)))
                .isEqualTo(LocalDateTime.of(2026, 12, 23, 1, 30));
        assertThat(PlatformTime.inAddis(null)).isNull();
    }

    private LocalDateTime read(String text) throws Exception {
        return mapper.readValue("{\"at\":\"" + text + "\"}", Moment.class).at();
    }
}
