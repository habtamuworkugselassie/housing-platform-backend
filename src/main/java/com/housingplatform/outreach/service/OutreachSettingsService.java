package com.housingplatform.outreach.service;

import com.housingplatform.outreach.domain.OutreachSettings;
import com.housingplatform.outreach.dto.OutreachDtos.SettingsRequest;

/** The switch and caps live in the database so an admin can change them without a restart. */
public interface OutreachSettingsService {

    /** The stored row, created from the environment defaults on first use. */
    OutreachSettings current();

    OutreachSettings update(SettingsRequest r);
}
