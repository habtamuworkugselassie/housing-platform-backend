package com.housingplatform.shared.service;

import java.time.LocalDate;

/** The Expo dates for a unit test: 9–13 January 2027 unless the test moves them. */
public class FixedExpoDates implements ExpoDatesService {

    private ExpoDates dates = new ExpoDates(LocalDate.of(2027, 1, 9), LocalDate.of(2027, 1, 13));

    @Override
    public ExpoDates current() {
        return dates;
    }

    @Override
    public ExpoDates update(LocalDate start, LocalDate end) {
        dates = new ExpoDates(start, end);
        return dates;
    }
}
