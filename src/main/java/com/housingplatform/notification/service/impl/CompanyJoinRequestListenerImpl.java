package com.housingplatform.notification.service.impl;

import com.housingplatform.identity.dto.CompanyJoinRequestEvents;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Writes one notification for each of a company's own admins when someone asks to join it, so they
 * can approve or reject the request from their workspace. Mirrors {@link AdminAlertListenerImpl}:
 * after commit, off the request thread, in its own transaction; a failure is logged and never
 * undoes the join request.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CompanyJoinRequestListenerImpl {

    private static final int TITLE_MAX = 255;
    private static final String ACTION_PATH = "/workspace/company/members";

    private final NotificationRepository notificationRepository;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onJoinRequestRaised(CompanyJoinRequestEvents.Raised event) {
        try {
            String applicant = event.applicantName() == null ? "Someone" : event.applicantName();
            String company = event.companyName() == null ? "your company" : event.companyName();
            String title = truncate("New request to join " + company);
            String message =
                    applicant
                            + " asked to join "
                            + company
                            + ". Review the request and approve or decline it in your workspace.";
            List<Notification> notifications = new ArrayList<>();
            for (UUID adminId :
                    event.adminUserIds().stream()
                            .filter(id -> id != null && !id.equals(event.actorUserId()))
                            .distinct()
                            .toList()) {
                Notification notification =
                        Notification.builder()
                                .userId(adminId)
                                .title(title)
                                .message(message)
                                .type(Notification.NotificationType.COMPANY_JOIN_REQUEST)
                                .status(Notification.NotificationStatus.SENT)
                                .actionUrl(ACTION_PATH)
                                .actorUserId(event.actorUserId())
                                .targetType("OrganizationJoinRequest")
                                .targetId(event.requestId())
                                .build();
                notifications.add(notification);
            }
            notificationRepository.saveAll(notifications);
            log.info(
                    "Join request {} for company {}: {} company admins notified",
                    event.requestId(),
                    event.organizationId(),
                    notifications.size());
        } catch (RuntimeException e) {
            log.warn("Could not notify the admins of company {}", event.organizationId(), e);
        }
    }

    private static String truncate(String s) {
        return s.length() > TITLE_MAX ? s.substring(0, TITLE_MAX) : s;
    }
}
