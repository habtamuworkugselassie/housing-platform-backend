package com.housingplatform.exhibition.service;

import com.housingplatform.exhibition.dto.LiveReportDecision;
import com.housingplatform.exhibition.dto.LiveReportRequest;
import com.housingplatform.exhibition.dto.LiveReportResponse;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Viewers report objectionable broadcasts; admins review the reports. */
public interface LiveReportService {

    /** Anyone watching may report a broadcast that is live or has a replay. */
    void report(UUID broadcastId, LiveReportRequest request, String ip);

    /** Reports for admins, newest first: only the open ones, or the latest of every status. */
    List<LiveReportResponse> list(boolean openOnly);

    /**
     * Closes a report. Taking the broadcast down ends it, removes its replay from the public list
     * and closes every other open report on it.
     */
    LiveReportResponse decide(UUID reportId, LiveReportDecision decision);

    /** How many open reports each of these broadcasts has; broadcasts with none are left out. */
    Map<UUID, Long> openCounts(Collection<UUID> broadcastIds);
}
