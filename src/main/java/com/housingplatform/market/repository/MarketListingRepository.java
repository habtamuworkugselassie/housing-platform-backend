package com.housingplatform.market.repository;

import com.housingplatform.market.domain.MarketListing;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MarketListingRepository
        extends JpaRepository<MarketListing, UUID>, JpaSpecificationExecutor<MarketListing> {
    Optional<MarketListing> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<MarketListing> findByOrganizationIdOrderByUpdatedAtDesc(UUID organizationId);

    List<MarketListing> findByOrganizationIdAndStatusOrderByPublishedAtDesc(
            UUID organizationId, MarketListing.Status status);

    long countByCategoryIdAndStatus(UUID categoryId, MarketListing.Status status);

    long countByCategoryId(UUID categoryId);

    long countByKindAndStatus(
            com.housingplatform.market.domain.MarketCategory.Kind kind,
            MarketListing.Status status);

    @Modifying
    @Query("update MarketListing l set l.viewCount = l.viewCount + 1 where l.id = :id")
    void incrementViews(@Param("id") UUID id);

    @Modifying
    @Query("update MarketListing l set l.enquiryCount = l.enquiryCount + 1 where l.id = :id")
    void incrementEnquiries(@Param("id") UUID id);
}
