package com.housingplatform.shared.service.impl;

import com.housingplatform.shared.domain.SiteSetting;
import com.housingplatform.shared.repository.SiteSettingRepository;
import com.housingplatform.shared.service.ExpoDates;
import com.housingplatform.shared.service.ExpoDatesService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ExpoDatesServiceImpl implements ExpoDatesService {

    static final String KEY_START = "EXPO_START_DATE";
    static final String KEY_END = "EXPO_END_DATE";

    private final SiteSettingRepository settings;

    /** Used until a super admin saves the dates. */
    @Value("${app.expo.start-date:2027-01-09}")
    private String defaultStart;

    @Value("${app.expo.end-date:2027-01-13}")
    private String defaultEnd;

    @Override
    @Transactional(readOnly = true)
    public ExpoDates current() {
        ExpoDates fallback =
                new ExpoDates(LocalDate.parse(defaultStart), LocalDate.parse(defaultEnd));
        String start = settings.findById(KEY_START).map(SiteSetting::getSettingValue).orElse(null);
        String end = settings.findById(KEY_END).map(SiteSetting::getSettingValue).orElse(null);
        if (start == null || end == null) return fallback;
        try {
            return new ExpoDates(LocalDate.parse(start.trim()), LocalDate.parse(end.trim()));
        } catch (DateTimeParseException | IllegalArgumentException e) {
            log.warn("Stored Expo dates {} to {} cannot be read: {}", start, end, e.getMessage());
            return fallback;
        }
    }

    @Override
    @Transactional
    public ExpoDates update(LocalDate start, LocalDate end) {
        ExpoDates dates = new ExpoDates(start, end);
        save(KEY_START, start.toString());
        save(KEY_END, end.toString());
        return dates;
    }

    private void save(String key, String value) {
        SiteSetting row =
                settings.findById(key).orElse(SiteSetting.builder().settingKey(key).build());
        row.setSettingValue(value);
        settings.save(row);
    }
}
