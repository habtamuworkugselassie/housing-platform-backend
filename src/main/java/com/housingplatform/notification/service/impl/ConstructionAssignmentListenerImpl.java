package com.housingplatform.notification.service.impl;

import com.housingplatform.construction.dto.ConstructionAssignmentEvent;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tells a person they were given a task or an issue of a construction project, after the save is
 * committed; a failure is logged and never undoes the assignment.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConstructionAssignmentListenerImpl {

    private static final int TITLE_MAX = 255;

    private final NotificationRepository notificationRepository;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAssigned(ConstructionAssignmentEvent event) {
        try {
            boolean issue = "ProjectIssue".equals(event.targetType());
            String project = event.projectName() == null ? "a project" : event.projectName();
            String title =
                    (issue ? "An issue was given to you: " : "A task was given to you: ")
                            + event.title();
            notificationRepository.save(
                    Notification.builder()
                            .userId(event.userId())
                            .title(
                                    title.length() > TITLE_MAX
                                            ? title.substring(0, TITLE_MAX)
                                            : title)
                            .message(
                                    "\""
                                            + event.title()
                                            + "\" in "
                                            + project
                                            + " is yours now. Open the project to see the details.")
                            .type(Notification.NotificationType.CONSTRUCTION_ASSIGNED)
                            .status(Notification.NotificationStatus.SENT)
                            .actionUrl("/workspace/construction/projects/" + event.projectId())
                            .actorUserId(event.actorUserId())
                            .targetType(event.targetType())
                            .targetId(event.targetId())
                            .build());
        } catch (RuntimeException e) {
            log.warn(
                    "Could not tell user {} about {} {}",
                    event.userId(),
                    event.targetType(),
                    event.targetId(),
                    e);
        }
    }
}
