package com.housingplatform.notification.repository;

import com.housingplatform.notification.domain.Notification;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface NotificationRepository
        extends JpaRepository<Notification, UUID>, JpaSpecificationExecutor<Notification> {
    List<Notification> findByUserId(UUID userId);

    List<Notification> findByUserIdAndIsRead(UUID userId, Boolean isRead);

    List<Notification> findByStatus(Notification.NotificationStatus status);

    Long countByUserIdAndIsReadFalse(UUID userId);

    /** The accounts already told about this record with a notification of this type. */
    @Query(
            "SELECT n.userId FROM Notification n WHERE n.type = :type AND n.targetType = :targetType AND n.targetId = :targetId")
    List<UUID> findUserIdsTold(
            @Param("type") Notification.NotificationType type,
            @Param("targetType") String targetType,
            @Param("targetId") UUID targetId);

    @Modifying
    @Query(
            "UPDATE Notification n SET n.isRead = true, n.readAt = :readAt WHERE n.userId = :userId AND n.isRead = false")
    void markAllAsRead(@Param("userId") UUID userId, @Param("readAt") LocalDateTime readAt);
}
