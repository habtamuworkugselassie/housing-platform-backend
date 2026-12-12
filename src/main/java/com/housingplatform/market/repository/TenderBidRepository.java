package com.housingplatform.market.repository;

import com.housingplatform.market.domain.TenderBid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TenderBidRepository extends JpaRepository<TenderBid, UUID> {
    List<TenderBid> findByTenderIdOrderBySubmittedAtAsc(UUID tenderId);

    Optional<TenderBid> findByTenderIdAndBidderId(UUID tenderId, UUID bidderId);

    List<TenderBid> findByBidderIdOrderByUpdatedAtDesc(UUID bidderId);

    long countByTenderIdAndStatusIn(UUID tenderId, List<TenderBid.Status> statuses);
}
