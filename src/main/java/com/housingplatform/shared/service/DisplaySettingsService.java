package com.housingplatform.shared.service;

import com.housingplatform.shared.dto.DisplaySettingsResponse;
import com.housingplatform.shared.dto.DisplaySettingsUpdateRequest;

public interface DisplaySettingsService {

    DisplaySettingsResponse getDisplaySettings();

    DisplaySettingsResponse updateDisplaySettings(DisplaySettingsUpdateRequest request);

    /** Whether phones with a testing build are asked to report what fails (the app's debugging). */
    boolean appDebug();

    void setAppDebug(boolean on);
}
