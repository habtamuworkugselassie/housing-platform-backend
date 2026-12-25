package com.housingplatform.property.repository;

import com.housingplatform.property.domain.PropertyVerificationAuditLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PropertyVerificationAuditLogRepository
        extends JpaRepository<PropertyVerificationAuditLog, UUID> {

    List<PropertyVerificationAuditLog> findByVerificationIdOrderByCreatedAtAsc(UUID verificationId);
}
