package com.housingplatform.ledger.repository;

import com.housingplatform.ledger.domain.LedgerOperation;
import com.housingplatform.ledger.domain.OperationKind;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerOperationRepository extends JpaRepository<LedgerOperation, UUID> {

    Optional<LedgerOperation> findByKindAndSubjectKey(OperationKind kind, String subjectKey);
}
