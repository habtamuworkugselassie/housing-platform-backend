package com.housingplatform.notification.service.impl;

import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.notification.service.AdminAlertListener;
import com.housingplatform.shared.dto.AdminAlert;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminAlertListenerImpl implements AdminAlertListener {

    /** Who works in the admin portal. A finance admin sees the books only and is not told. */
    private static final List<User.UserRole> ADMIN_ROLES =
            List.of(User.UserRole.ADMIN, User.UserRole.SUPER_ADMIN);

    private static final int TITLE_MAX = 255;

    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;

    /**
     * Runs after the change is committed (nothing is announced that was rolled back), off the
     * request's thread and in its own transaction: a failure here is logged and never undoes or
     * slows what the person did.
     */
    @Override
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAdminAlert(AdminAlert alert) {
        try {
            List<UUID> admins =
                    userRepository.findIdsByRolesAndStatus(ADMIN_ROLES, User.UserStatus.ACTIVE);
            // Told once about one record: an alert published again adds nothing.
            Set<UUID> told =
                    alert.targetId() == null
                            ? Set.of()
                            : new HashSet<>(
                                    notificationRepository.findUserIdsTold(
                                            Notification.NotificationType.ADMIN_ALERT,
                                            alert.targetType(),
                                            alert.targetId()));
            List<Notification> notifications =
                    admins.stream()
                            .filter(id -> !id.equals(alert.actorUserId()))
                            .filter(id -> !told.contains(id))
                            .map(id -> toNotification(id, alert))
                            .toList();
            notificationRepository.saveAll(notifications);
            log.info(
                    "Admin alert \"{}\" about {} {}: {} admins notified",
                    alert.title(),
                    alert.targetType(),
                    alert.targetId(),
                    notifications.size());
        } catch (RuntimeException e) {
            log.warn(
                    "Could not notify the admins of \"{}\" about {} {}",
                    alert.title(),
                    alert.targetType(),
                    alert.targetId(),
                    e);
        }
    }

    private static Notification toNotification(UUID adminId, AdminAlert alert) {
        String title = alert.title() == null ? "" : alert.title().trim();
        return Notification.builder()
                .userId(adminId)
                .title(title.length() > TITLE_MAX ? title.substring(0, TITLE_MAX) : title)
                .message(alert.message() == null ? "" : alert.message().trim())
                .type(Notification.NotificationType.ADMIN_ALERT)
                .status(Notification.NotificationStatus.SENT)
                .actionUrl(alert.actionPath())
                .actorUserId(alert.actorUserId())
                .targetType(alert.targetType())
                .targetId(alert.targetId())
                .build();
    }
}
