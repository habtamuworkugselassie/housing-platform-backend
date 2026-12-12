package com.housingplatform.shared.service;

import com.housingplatform.shared.dto.DisplaySettingsResponse;
import com.housingplatform.shared.dto.DisplaySettingsUpdateRequest;

public interface DisplaySettingsService {

    DisplaySettingsResponse getDisplaySettings();

    DisplaySettingsResponse updateDisplaySettings(DisplaySettingsUpdateRequest request);
}
