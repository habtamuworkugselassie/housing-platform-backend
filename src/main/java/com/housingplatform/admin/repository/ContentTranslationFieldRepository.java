package com.housingplatform.admin.repository;

import com.housingplatform.admin.domain.ContentTranslationField;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ContentTranslationFieldRepository
        extends JpaRepository<ContentTranslationField, UUID> {
    Optional<ContentTranslationField> findByName(String name);
}
