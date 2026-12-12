package com.housingplatform.market.repository;

import com.housingplatform.market.domain.MarketCategory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MarketCategoryRepository extends JpaRepository<MarketCategory, UUID> {
    Optional<MarketCategory> findBySlug(String slug);

    List<MarketCategory> findAllByOrderBySortOrderAscNameEnAsc();

    List<MarketCategory> findByActiveTrueOrderBySortOrderAscNameEnAsc();

    List<MarketCategory> findByParentIdOrderBySortOrderAsc(UUID parentId);

    boolean existsBySlugIgnoreCase(String slug);
}
