package com.housingplatform.market.repository;

import com.housingplatform.market.domain.TenderBidderPrefs;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TenderBidderPrefsRepository extends JpaRepository<TenderBidderPrefs, UUID> {}
