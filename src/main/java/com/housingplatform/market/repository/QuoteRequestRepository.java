package com.housingplatform.market.repository;

import com.housingplatform.market.domain.QuoteRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface QuoteRequestRepository extends JpaRepository<QuoteRequest, UUID> {
    List<QuoteRequest> findByBuyerUserIdOrderByCreatedAtDesc(UUID buyerUserId);

    List<QuoteRequest> findBySellerIdOrderByCreatedAtDesc(UUID sellerId);

    long countBySellerIdAndStatus(UUID sellerId, QuoteRequest.Status status);
}
