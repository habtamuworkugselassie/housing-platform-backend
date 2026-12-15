package com.housingplatform.ledger.repository;

import com.housingplatform.ledger.domain.FinancialTransaction;
import com.housingplatform.ledger.domain.TransactionRelationship;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface FinancialTransactionRepository
        extends JpaRepository<FinancialTransaction, UUID>,
                JpaSpecificationExecutor<FinancialTransaction> {

    Optional<FinancialTransaction> findByIdempotencyKey(String idempotencyKey);

    List<FinancialTransaction> findByOperationIdOrderByCreatedAtAsc(UUID operationId);

    Optional<FinancialTransaction> findByRelatedTransactionIdAndRelationship(
            UUID relatedTransactionId, TransactionRelationship relationship);

    List<FinancialTransaction> findByRelatedTransactionIdInAndRelationship(
            Collection<UUID> relatedTransactionIds, TransactionRelationship relationship);

    List<FinancialTransaction> findByTypeAndPayeeIdOrderByCreatedAtDesc(String type, UUID payeeId);

    List<FinancialTransaction> findByTypeOrderByCreatedAtDesc(String type);
}
