package com.housingplatform.admin.repository;

import com.housingplatform.admin.domain.ContentTranslationSettings;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ContentTranslationSettingsRepository
        extends JpaRepository<ContentTranslationSettings, UUID> {}
