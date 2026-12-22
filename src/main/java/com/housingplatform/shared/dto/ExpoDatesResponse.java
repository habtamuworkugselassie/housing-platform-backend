package com.housingplatform.shared.dto;

import com.housingplatform.shared.service.ExpoDates;
import java.time.LocalDate;
import java.util.Map;

/**
 * The Expo's dates and every written form of them, by placeholder name: the website and the app
 * show these and never write the date themselves.
 */
public record ExpoDatesResponse(LocalDate startDate, LocalDate endDate, Map<String, String> texts) {

    public static ExpoDatesResponse of(ExpoDates dates) {
        return new ExpoDatesResponse(dates.start(), dates.end(), dates.placeholders());
    }
}
