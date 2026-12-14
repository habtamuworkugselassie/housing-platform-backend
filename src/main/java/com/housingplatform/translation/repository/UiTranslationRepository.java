package com.housingplatform.translation.repository;

import com.housingplatform.translation.domain.UiTranslation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UiTranslationRepository extends JpaRepository<UiTranslation, UUID> {
    Optional<UiTranslation> findByLocaleAndSourceHash(String locale, String sourceHash);

    List<UiTranslation> findByLocaleOrderByUpdatedAtDesc(String locale);
}
