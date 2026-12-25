package com.housingplatform.moderation.service.impl;

import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.moderation.domain.ContentReport;
import com.housingplatform.moderation.dto.ContentReportRequest;
import com.housingplatform.moderation.dto.ContentReportResponse;
import com.housingplatform.moderation.repository.ContentReportRepository;
import com.housingplatform.moderation.service.ContentReportService;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link ContentReportService}. */
@Service
@RequiredArgsConstructor
public class ContentReportServiceImpl implements ContentReportService {

    private final ContentReportRepository reports;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    @Override
    @Transactional
    public void submit(ContentReportRequest request) {
        UUID reporter = UserContext.getCurrentUserIdOrNull();
        String targetId = request.getTargetId().trim();
        // "Something else" with nothing written tells the admin nothing: they see a name and no
        // fault. The other reasons say what is wrong by themselves.
        if (request.getReason() == ContentReport.Reason.OTHER
                && blankToNull(request.getDetails()) == null) {
            throw new BusinessException(
                    "Please write what is wrong, so our team knows what to look at.");
        }
        if (reporter != null
                && reports.existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(
                        reporter, request.getTargetType(), targetId, ContentReport.Status.OPEN)) {
            return; // already reported by this person and still waiting
        }
        ContentReport saved =
                reports.save(
                        ContentReport.builder()
                                .targetType(request.getTargetType())
                                .targetId(targetId)
                                .targetTitle(blankToNull(request.getTargetTitle()))
                                .reason(request.getReason())
                                .details(blankToNull(request.getDetails()))
                                .reporterUserId(reporter)
                                .build());
        String what = saved.getTargetTitle() != null ? saved.getTargetTitle() : saved.getTargetId();
        events.publishEvent(
                AdminAlert.about(
                        saved,
                        "Content was reported",
                        what
                                + " ("
                                + words(saved.getTargetType())
                                + ") was reported: "
                                + words(saved.getReason())
                                + ".",
                        "/admin/reports"));
    }

    /** An enum's name as it is read: PROPERTY_LISTING -> "property listing". */
    private static String words(Enum<?> value) {
        return value == null ? "" : value.name().toLowerCase().replace('_', ' ');
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ContentReportResponse> adminList(ContentReport.Status status, Pageable pageable) {
        Page<ContentReport> page =
                status == null ? reports.findAll(pageable) : reports.findByStatus(status, pageable);
        return page.map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public long countOpen() {
        return reports.countByStatus(ContentReport.Status.OPEN);
    }

    @Override
    @Transactional
    public ContentReportResponse resolve(UUID id, String note) {
        ContentReport report =
                reports.findById(id).orElseThrow(() -> new ResourceNotFoundException("Report", id));
        report.setStatus(ContentReport.Status.RESOLVED);
        report.setResolvedBy(UserContext.getCurrentUserIdOrNull());
        report.setResolvedAt(LocalDateTime.now());
        report.setResolutionNote(blankToNull(note));
        return toResponse(reports.save(report));
    }

    private ContentReportResponse toResponse(ContentReport r) {
        String reporterName =
                r.getReporterUserId() == null
                        ? null
                        : users.findById(r.getReporterUserId())
                                .map(ContentReportServiceImpl::displayName)
                                .orElse(null);
        return new ContentReportResponse(
                r.getId(),
                r.getTargetType(),
                r.getTargetId(),
                r.getTargetTitle(),
                r.getReason(),
                r.getDetails(),
                r.getReporterUserId(),
                reporterName,
                r.getStatus(),
                r.getCreatedAt(),
                r.getResolvedAt(),
                r.getResolutionNote());
    }

    private static String displayName(User u) {
        String name =
                ((u.getFirstName() == null ? "" : u.getFirstName())
                                + " "
                                + (u.getLastName() == null ? "" : u.getLastName()))
                        .trim();
        return name.isEmpty() ? u.getEmail() : name;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
