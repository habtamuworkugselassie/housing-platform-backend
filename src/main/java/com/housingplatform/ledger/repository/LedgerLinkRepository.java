package com.housingplatform.ledger.repository;

import com.housingplatform.ledger.domain.LedgerLink;
import com.housingplatform.ledger.domain.LinkType;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerLinkRepository extends JpaRepository<LedgerLink, UUID> {

    List<LedgerLink> findByOperationIdOrderByLinkTypeAscLabelAsc(UUID operationId);

    List<LedgerLink> findByOperationIdIn(Collection<UUID> operationIds);

    boolean existsByOperationIdAndLinkTypeAndRefId(UUID operationId, LinkType linkType, UUID refId);

    List<LedgerLink> findByLinkTypeAndRefId(LinkType linkType, UUID refId);
}
