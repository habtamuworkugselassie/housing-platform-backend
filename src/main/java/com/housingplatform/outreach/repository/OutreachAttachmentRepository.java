package com.housingplatform.outreach.repository;

import com.housingplatform.outreach.domain.OutreachAttachment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OutreachAttachmentRepository extends JpaRepository<OutreachAttachment, UUID> {
    List<OutreachAttachment> findByContactIdOrderByCreatedAtAsc(UUID contactId);

    Optional<OutreachAttachment> findByIdAndContactId(UUID id, UUID contactId);

    long countByContactId(UUID contactId);
}
