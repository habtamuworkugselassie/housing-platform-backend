package com.housingplatform.market.repository;

import com.housingplatform.market.domain.MarketListingPriceHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MarketListingPriceHistoryRepository
        extends JpaRepository<MarketListingPriceHistory, UUID> {
    List<MarketListingPriceHistory> findTop60ByListingIdOrderByRecordedAtDesc(UUID listingId);

    void deleteByListingId(UUID listingId);
}
