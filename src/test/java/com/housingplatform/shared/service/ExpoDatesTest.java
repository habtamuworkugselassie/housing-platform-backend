package com.housingplatform.shared.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ExpoDatesTest {

    private static final ExpoDates JANUARY =
            new ExpoDates(LocalDate.of(2027, 1, 9), LocalDate.of(2027, 1, 13));

    @Test
    void writesTheDatesInEveryForm() {
        assertThat(JANUARY.dates()).isEqualTo("9–13 January 2027");
        assertThat(JANUARY.datesShort()).isEqualTo("9–13 January");
        assertThat(JANUARY.datesAbbr()).isEqualTo("9–13 Jan 2027");
        assertThat(JANUARY.month()).isEqualTo("January");
        assertThat(JANUARY.ethiopianMonthAm()).isEqualTo("ጥር");
        assertThat(JANUARY.ethiopianDates()).isEqualTo("Tir 01–05, 2019 E.C.");
        assertThat(JANUARY.datesAm()).isEqualTo("ጃንዋሪ 9–13, 2027");
        assertThat(JANUARY.fromToAm()).isEqualTo("ከጃንዋሪ 9 እስከ 13 ቀን 2027");
        assertThat(JANUARY.ethiopianDatesAm()).isEqualTo("ጥር 01–05, 2019 ዓ.ም");
        assertThat(JANUARY.ethiopianDatesShortAm()).isEqualTo("ጥር 01–05");
        assertThat(JANUARY.ethiopianFromToAm()).isEqualTo("ከጥር 1 እስከ 5 ቀን 2019 ዓ.ም");
    }

    @Test
    void followsAChangeOfDate() {
        ExpoDates february = new ExpoDates(LocalDate.of(2027, 2, 20), LocalDate.of(2027, 2, 24));
        assertThat(february.dates()).isEqualTo("20–24 February 2027");
        assertThat(february.ethiopianDates()).isEqualTo("Yekatit 13–17, 2019 E.C.");
        assertThat(february.ethiopianDatesAm()).isEqualTo("የካቲት 13–17, 2019 ዓ.ም");
        assertThat(
                        february.fill(
                                "Expo, {{expo_dates}} ({{expo_ethiopian_dates}}) in {{expo_month}}"))
                .isEqualTo("Expo, 20–24 February 2027 (Yekatit 13–17, 2019 E.C.) in February");
    }

    @Test
    void writesARangeThatCrossesAMonth() {
        ExpoDates d = new ExpoDates(LocalDate.of(2027, 2, 27), LocalDate.of(2027, 3, 3));
        assertThat(d.dates()).isEqualTo("27 February – 3 March 2027");
        assertThat(d.datesAm()).isEqualTo("ፌብሩዋሪ 27 – ማርች 3, 2027");
        assertThat(d.fromToAm()).isEqualTo("ከፌብሩዋሪ 27 እስከ ማርች 3 ቀን 2027");
    }

    @Test
    void knowsTheEthiopianCalendar() {
        assertThat(ExpoDates.ethiopian(LocalDate.of(2026, 9, 11)))
                .isEqualTo(new ExpoDates.Ethiopian(2019, 1, 1));
        assertThat(ExpoDates.ethiopian(LocalDate.of(2027, 9, 11)))
                .isEqualTo(new ExpoDates.Ethiopian(2019, 13, 6));
        assertThat(ExpoDates.ethiopian(LocalDate.of(2027, 9, 12)))
                .isEqualTo(new ExpoDates.Ethiopian(2020, 1, 1));
        assertThat(ExpoDates.ethiopian(LocalDate.of(2018, 7, 30)))
                .isEqualTo(new ExpoDates.Ethiopian(2010, 11, 23));
    }

    @Test
    void refusesAnEndBeforeTheStart() {
        assertThatThrownBy(() -> new ExpoDates(LocalDate.of(2027, 1, 13), LocalDate.of(2027, 1, 9)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
