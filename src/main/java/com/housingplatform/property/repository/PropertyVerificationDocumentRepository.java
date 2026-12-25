package com.housingplatform.property.repository;

import com.housingplatform.property.domain.PropertyVerificationDocument;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PropertyVerificationDocumentRepository
        extends JpaRepository<PropertyVerificationDocument, UUID> {

    @EntityGraph(attributePaths = "document")
    List<PropertyVerificationDocument> findByVerificationIdOrderByCreatedAtAsc(UUID verificationId);

    void deleteByVerificationId(UUID verificationId);
}
