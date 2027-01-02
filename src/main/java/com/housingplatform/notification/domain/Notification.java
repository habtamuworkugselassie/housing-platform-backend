package com.housingplatform.notification.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class Notification extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationStatus status;

    @Column(nullable = false)
    @Builder.Default
    private Boolean isRead = false;

    private LocalDateTime readAt;

    @Column(columnDefinition = "TEXT")
    private String actionUrl; // Optional: link to related resource

    /** Who caused it, when that was a signed-in account. */
    @Column(name = "actor_user_id")
    private UUID actorUserId;

    /** The record it is about: the entity's name and its id. */
    @Column(name = "target_type", length = 100)
    private String targetType;

    @Column(name = "target_id")
    private UUID targetId;

    public enum NotificationType {
        LOAN_STATUS_UPDATE,
        PROPERTY_VERIFICATION,
        PAYMENT_RECEIVED,
        PURCHASE_ORDER_UPDATE,
        SYSTEM_ALERT,
        /** Something an admin has to look at; written for every admin. */
        ADMIN_ALERT,
        /** Someone asked to join a company; written for that company's own admins. */
        COMPANY_JOIN_REQUEST,
        /** Someone was given a task or an issue of a construction project; written for them. */
        CONSTRUCTION_ASSIGNED
    }

    public enum NotificationStatus {
        PENDING,
        SENT,
        FAILED
    }
}
