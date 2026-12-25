package com.housingplatform.loan.repository;

import com.housingplatform.loan.domain.LoanApplication;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LoanApplicationRepository
        extends JpaRepository<LoanApplication, UUID>,
                org.springframework.data.jpa.repository.JpaSpecificationExecutor<LoanApplication> {
    List<LoanApplication> findByBuyerId(UUID buyerId);

    List<LoanApplication> findByBankId(UUID bankId);

    List<LoanApplication> findByPropertyId(UUID propertyId);

    List<LoanApplication> findByStatus(LoanApplication.LoanApplicationStatus status);

    List<LoanApplication> findByBuyerIdAndStatus(
            UUID buyerId, LoanApplication.LoanApplicationStatus status);

    List<LoanApplication> findByBankIdAndStatus(
            UUID bankId, LoanApplication.LoanApplicationStatus status);
}
