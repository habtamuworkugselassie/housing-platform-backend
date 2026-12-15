package com.housingplatform.ledger.repository;

import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.JournalRequest;
import com.housingplatform.ledger.domain.JournalStatus;
import com.housingplatform.ledger.domain.OperationKind;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalRequestRepository extends JpaRepository<JournalRequest, UUID> {

    List<JournalRequest> findByStatusOrderByPreparedAtDesc(JournalStatus status);

    List<JournalRequest> findTop200ByOrderByPreparedAtDesc();

    Optional<JournalRequest> findByRequestKey(String requestKey);

    List<JournalRequest> findByKindAndOperationKindAndOperationSubjectIdAndStatusIn(
            JournalKind kind,
            OperationKind operationKind,
            UUID operationSubjectId,
            Collection<JournalStatus> statuses);

    List<JournalRequest> findByKindAndStatus(JournalKind kind, JournalStatus status);
}
