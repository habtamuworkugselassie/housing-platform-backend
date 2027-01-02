package com.housingplatform.construction.service;

import com.housingplatform.construction.dto.DailyLogRequest;
import com.housingplatform.construction.dto.DailyLogResponse;
import java.util.List;
import java.util.UUID;

/** A construction project's site diary: one entry per day. Access follows the project. */
public interface DailyLogService {

    /** Newest day first. */
    List<DailyLogResponse> getLogs(UUID projectId);

    /** Written by the caller; a second entry for the same day is refused. */
    DailyLogResponse create(UUID projectId, DailyLogRequest request);

    DailyLogResponse update(UUID projectId, UUID logId, DailyLogRequest request);

    void delete(UUID projectId, UUID logId);
}
