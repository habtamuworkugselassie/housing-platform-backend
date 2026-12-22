package com.housingplatform.admin.repository;

import com.housingplatform.admin.domain.ContentTranslation;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface ContentTranslationRepository
        extends JpaRepository<ContentTranslation, UUID>,
                JpaSpecificationExecutor<ContentTranslation> {

    Optional<ContentTranslation> findByLocaleAndSourceHash(String locale, String sourceHash);

    List<ContentTranslation> findByLocaleAndSourceHashIn(
            String locale, Collection<String> sourceHashes);

    List<ContentTranslation> findByStatusOrderByCreatedAtAsc(
            ContentTranslation.Status status, Pageable page);

    long countByLocaleAndStatus(String locale, ContentTranslation.Status status);
}
