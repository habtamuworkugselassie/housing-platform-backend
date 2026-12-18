package com.housingplatform.moderation.service;

import com.housingplatform.moderation.domain.ContentReport;
import com.housingplatform.moderation.dto.ContentReportRequest;
import com.housingplatform.moderation.dto.ContentReportResponse;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Reports of content that should not be on the platform, and their follow-up by an admin. */
public interface ContentReportService {

    /**
     * Anyone may report, signed in or not. The same person reporting the same thing twice is one
     * report.
     */
    void submit(ContentReportRequest request);

    Page<ContentReportResponse> adminList(ContentReport.Status status, Pageable pageable);

    long countOpen();

    ContentReportResponse resolve(UUID id, String note);
}
