package com.housingplatform.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.moderation.domain.ContentReport;
import com.housingplatform.moderation.dto.ContentReportRequest;
import com.housingplatform.moderation.repository.ContentReportRepository;
import com.housingplatform.moderation.service.ContentReportService;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.shared.dto.AdminAlert;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Something an admin must look at reaches every admin's bell: one notification each, written after
 * the change is committed, leading to the admin page where it is dealt with. Nobody else is told.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AdminAlertIT extends BaseIntegrationTest {

    @Autowired ContentReportService reportService;
    @Autowired ContentReportRepository reports;
    @Autowired NotificationRepository notifications;
    @Autowired UserRepository users;
    @Autowired com.housingplatform.notification.service.AdminAlertListener listener;

    private final List<UUID> created = new ArrayList<>();
    private String targetId;

    private User user(String first, User.UserRole role, User.UserStatus status) {
        User u =
                users.saveAndFlush(
                        User.builder()
                                .email(first.toLowerCase() + System.nanoTime() + "@example.com")
                                .passwordHash("$2a$10$hash")
                                .firstName(first)
                                .lastName("Alerttest")
                                .status(status)
                                .emailVerified(true)
                                .roles(new HashSet<>(Set.of(role)))
                                .build());
        created.add(u.getId());
        return u;
    }

    @AfterEach
    void cleanUp() {
        created.forEach(
                id -> {
                    notifications.deleteAll(notifications.findByUserId(id));
                    users.deleteById(id);
                });
        reports.findAll().stream()
                .filter(r -> r.getTargetId().equals(targetId))
                .forEach(reports::delete);
    }

    @Test
    void aReportedListingIsWrittenToEveryActiveAdminAndNobodyElse() throws Exception {
        User admin = user("Admin", User.UserRole.ADMIN, User.UserStatus.ACTIVE);
        User owner = user("Owner", User.UserRole.SUPER_ADMIN, User.UserStatus.ACTIVE);
        User gone = user("Gone", User.UserRole.ADMIN, User.UserStatus.SUSPENDED);
        User finance = user("Finance", User.UserRole.FINANCE_ADMIN, User.UserStatus.ACTIVE);
        User buyer = user("Buyer", User.UserRole.BUYER, User.UserStatus.ACTIVE);

        targetId = UUID.randomUUID().toString();
        ContentReportRequest request = new ContentReportRequest();
        request.setTargetType(ContentReport.TargetType.LISTING);
        request.setTargetId(targetId);
        request.setTargetTitle("Cement 42.5R");
        request.setReason(ContentReport.Reason.values()[0]);
        request.setDetails("The price is not real.");
        reportService.submit(request);

        // Written in the background, after the report is saved.
        long until = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (notifications.findByUserId(owner.getId()).isEmpty() && System.nanoTime() < until) {
            Thread.sleep(50);
        }

        for (User a : List.of(admin, owner)) {
            List<Notification> got = notifications.findByUserId(a.getId());
            assertThat(got).hasSize(1);
            assertThat(got.get(0).getTitle()).isEqualTo("Content was reported");
            assertThat(got.get(0).getMessage()).contains("Cement 42.5R");
            assertThat(got.get(0).getActionUrl()).isEqualTo("/admin/reports");
            assertThat(got.get(0).getType()).isEqualTo(Notification.NotificationType.ADMIN_ALERT);
            assertThat(got.get(0).getIsRead()).isFalse();
            assertThat(got.get(0).getTargetType()).isEqualTo("ContentReport");
            assertThat(got.get(0).getTargetId()).isNotNull();
            assertThat(got.get(0).getCreatedAt()).isNotNull();
        }

        // Published again for the same record (a retry): nobody is told twice.
        Notification first = notifications.findByUserId(admin.getId()).get(0);
        listener.onAdminAlert(
                new AdminAlert(
                        first.getTitle(),
                        first.getMessage(),
                        first.getActionUrl(),
                        first.getTargetType(),
                        first.getTargetId(),
                        null));
        Thread.sleep(1500); // it runs in the background
        assertThat(notifications.findByUserId(admin.getId())).hasSize(1);
        assertThat(notifications.findByUserId(owner.getId())).hasSize(1);
        for (User other : List.of(gone, finance, buyer)) {
            assertThat(notifications.findByUserId(other.getId())).isEmpty();
        }
    }
}
