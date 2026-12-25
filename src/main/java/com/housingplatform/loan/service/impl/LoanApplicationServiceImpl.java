package com.housingplatform.loan.service.impl;

import com.housingplatform.loan.domain.LoanApplication;
import com.housingplatform.loan.domain.LoanApplicationStatusHistory;
import com.housingplatform.loan.dto.LoanApplicationEvents.LoanApplicationStatusChangedEvent;
import com.housingplatform.loan.dto.LoanApplicationRequest;
import com.housingplatform.loan.dto.LoanApplicationResponse;
import com.housingplatform.loan.dto.LoanApprovalRequest;
import com.housingplatform.loan.dto.LoanRejectionRequest;
import com.housingplatform.loan.repository.LoanApplicationRepository;
import com.housingplatform.loan.service.LoanApplicationMapper;
import com.housingplatform.loan.service.LoanApplicationService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class LoanApplicationServiceImpl implements LoanApplicationService {

    private final LoanApplicationRepository loanApplicationRepository;
    private final LoanApplicationMapper loanApplicationMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final com.housingplatform.identity.repository.UserRepository userRepository;
    private final com.housingplatform.identity.repository.OrganizationRepository
            organizationRepository;
    private final com.housingplatform.property.repository.PropertyRepository propertyRepository;

    /** Optional so the service still builds in unit tests that do not exercise the ledger. */
    private com.housingplatform.loan.service.LoanLedgerBook ledgerBook;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLedgerBook(com.housingplatform.loan.service.LoanLedgerBook ledgerBook) {
        this.ledgerBook = ledgerBook;
    }

    @Override
    public LoanApplicationResponse createLoanApplication(
            UUID buyerId, LoanApplicationRequest request) {
        LoanApplication application = loanApplicationMapper.toEntity(request);
        application.setBuyerId(buyerId);
        application.setStatus(LoanApplication.LoanApplicationStatus.SUBMITTED);

        // Add status history
        LoanApplicationStatusHistory history =
                LoanApplicationStatusHistory.builder()
                        .loanApplication(application)
                        .fromStatus(LoanApplication.LoanApplicationStatus.DRAFT)
                        .toStatus(LoanApplication.LoanApplicationStatus.SUBMITTED)
                        .changedBy(buyerId.toString())
                        .changedAt(LocalDateTime.now())
                        .build();
        application.getStatusHistory().add(history);

        LoanApplication saved = loanApplicationRepository.save(application);
        publishStatusChange(saved, history);
        return loanApplicationMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public LoanApplicationResponse getLoanApplicationById(UUID id) {
        LoanApplication application =
                loanApplicationRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("LoanApplication", id));
        return loanApplicationMapper.toResponse(application);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LoanApplicationResponse> getLoanApplicationsByBuyerId(UUID buyerId) {
        return loanApplicationRepository.findByBuyerId(buyerId).stream()
                .map(loanApplicationMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<LoanApplicationResponse> getLoanApplicationsByBankId(UUID bankId) {
        return loanApplicationRepository.findByBankId(bankId).stream()
                .map(loanApplicationMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public LoanApplicationResponse updateStatusToUnderReview(UUID bankId, UUID applicationId) {
        LoanApplication application =
                loanApplicationRepository
                        .findById(applicationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "LoanApplication", applicationId));

        if (!application.getBankId().equals(bankId)) {
            throw new IllegalArgumentException(
                    "Loan application does not belong to the specified bank");
        }

        if (application.getStatus() != LoanApplication.LoanApplicationStatus.SUBMITTED) {
            throw new BusinessException(
                    "Loan application must be in SUBMITTED status to move to UNDER_REVIEW");
        }

        application.setStatus(LoanApplication.LoanApplicationStatus.UNDER_REVIEW);

        // Add status history
        LoanApplicationStatusHistory history =
                LoanApplicationStatusHistory.builder()
                        .loanApplication(application)
                        .fromStatus(LoanApplication.LoanApplicationStatus.SUBMITTED)
                        .toStatus(LoanApplication.LoanApplicationStatus.UNDER_REVIEW)
                        .changedBy(bankId.toString())
                        .changedAt(LocalDateTime.now())
                        .notes("Application moved to review")
                        .build();
        application.getStatusHistory().add(history);

        LoanApplication saved = loanApplicationRepository.save(application);
        publishStatusChange(saved, history);
        return loanApplicationMapper.toResponse(saved);
    }

    @Override
    public LoanApplicationResponse approveLoanApplication(
            UUID bankId, UUID applicationId, LoanApprovalRequest request) {
        LoanApplication application =
                loanApplicationRepository
                        .findById(applicationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "LoanApplication", applicationId));

        if (!application.getBankId().equals(bankId)) {
            throw new IllegalArgumentException(
                    "Loan application does not belong to the specified bank");
        }

        if (application.getStatus() != LoanApplication.LoanApplicationStatus.UNDER_REVIEW) {
            throw new BusinessException(
                    "Loan application must be in UNDER_REVIEW status to be approved");
        }

        application.setStatus(LoanApplication.LoanApplicationStatus.APPROVED);
        application.setApprovedAmount(request.getApprovedAmount());
        application.setApprovedCurrency(
                request.getApprovedCurrency() != null
                        ? request.getApprovedCurrency()
                        : application.getCurrency());
        application.setApprovedInterestRate(request.getApprovedInterestRate());
        application.setApprovedTenureMonths(request.getApprovedTenureMonths());
        application.setApprovalNotes(request.getApprovalNotes());

        // Add status history
        LoanApplicationStatusHistory history =
                LoanApplicationStatusHistory.builder()
                        .loanApplication(application)
                        .fromStatus(LoanApplication.LoanApplicationStatus.UNDER_REVIEW)
                        .toStatus(LoanApplication.LoanApplicationStatus.APPROVED)
                        .changedBy(bankId.toString())
                        .changedAt(LocalDateTime.now())
                        .notes(request.getApprovalNotes())
                        .build();
        application.getStatusHistory().add(history);

        LoanApplication saved = loanApplicationRepository.save(application);
        if (ledgerBook != null) ledgerBook.sync(application);
        publishStatusChange(saved, history);
        return loanApplicationMapper.toResponse(saved);
    }

    @Override
    public LoanApplicationResponse rejectLoanApplication(
            UUID bankId, UUID applicationId, LoanRejectionRequest request) {
        LoanApplication application =
                loanApplicationRepository
                        .findById(applicationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "LoanApplication", applicationId));

        if (!application.getBankId().equals(bankId)) {
            throw new IllegalArgumentException(
                    "Loan application does not belong to the specified bank");
        }

        if (application.getStatus() != LoanApplication.LoanApplicationStatus.UNDER_REVIEW) {
            throw new BusinessException(
                    "Loan application must be in UNDER_REVIEW status to be rejected");
        }

        application.setStatus(LoanApplication.LoanApplicationStatus.REJECTED);
        application.setRejectionReason(request.getRejectionReason());

        // Add status history
        LoanApplicationStatusHistory history =
                LoanApplicationStatusHistory.builder()
                        .loanApplication(application)
                        .fromStatus(LoanApplication.LoanApplicationStatus.UNDER_REVIEW)
                        .toStatus(LoanApplication.LoanApplicationStatus.REJECTED)
                        .changedBy(bankId.toString())
                        .changedAt(LocalDateTime.now())
                        .notes(request.getRejectionReason())
                        .build();
        application.getStatusHistory().add(history);

        LoanApplication saved = loanApplicationRepository.save(application);
        publishStatusChange(saved, history);
        return loanApplicationMapper.toResponse(saved);
    }

    @Override
    public LoanApplicationResponse updateRequestedTerms(
            UUID applicationId, BigDecimal requestedAmount, Integer requestedTenureMonths) {
        LoanApplication application =
                loanApplicationRepository
                        .findById(applicationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "LoanApplication", applicationId));

        if (application.getStatus() != LoanApplication.LoanApplicationStatus.SUBMITTED) {
            throw new BusinessException(
                    "Loan application terms can only be changed while the application is SUBMITTED");
        }
        if (requestedAmount != null) {
            if (requestedAmount.signum() <= 0) {
                throw new BusinessException("Requested amount must be greater than 0");
            }
            application.setRequestedAmount(requestedAmount);
        }
        if (requestedTenureMonths != null) {
            if (requestedTenureMonths < 1) {
                throw new BusinessException("Requested tenure must be at least 1 month");
            }
            application.setRequestedTenureMonths(requestedTenureMonths);
        }
        return loanApplicationMapper.toResponse(loanApplicationRepository.save(application));
    }

    @Override
    public LoanApplicationResponse withdrawLoanApplication(UUID applicationId, String reason) {
        LoanApplication application =
                loanApplicationRepository
                        .findById(applicationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "LoanApplication", applicationId));

        LoanApplication.LoanApplicationStatus from = application.getStatus();
        if (from != LoanApplication.LoanApplicationStatus.SUBMITTED
                && from != LoanApplication.LoanApplicationStatus.UNDER_REVIEW) {
            return loanApplicationMapper.toResponse(application);
        }

        application.setStatus(LoanApplication.LoanApplicationStatus.CLOSED);
        LoanApplicationStatusHistory history =
                LoanApplicationStatusHistory.builder()
                        .loanApplication(application)
                        .fromStatus(from)
                        .toStatus(LoanApplication.LoanApplicationStatus.CLOSED)
                        .changedBy(application.getBuyerId().toString())
                        .changedAt(LocalDateTime.now())
                        .notes(reason != null ? reason : "Withdrawn by applicant")
                        .build();
        application.getStatusHistory().add(history);

        LoanApplication saved = loanApplicationRepository.save(application);
        publishStatusChange(saved, history);
        return loanApplicationMapper.toResponse(saved);
    }

    private void publishStatusChange(LoanApplication saved, LoanApplicationStatusHistory history) {
        eventPublisher.publishEvent(
                new LoanApplicationStatusChangedEvent(
                        saved.getId(), history.getFromStatus(), history.getToStatus()));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public org.springframework.data.domain.Page<LoanApplicationResponse> getAllLoanApplications(
            java.util.Map<String, String> params) {
        org.springframework.data.domain.Page<LoanApplication> page =
                loanApplicationRepository.findAll(
                        com.housingplatform.shared.repository.TableQuery.where(
                                LoanApplication.class, params),
                        com.housingplatform.shared.repository.TableQuery.page(
                                LoanApplication.class,
                                params,
                                org.springframework.data.domain.Sort.by(
                                        org.springframework.data.domain.Sort.Direction.DESC,
                                        "createdAt")));
        // The names an admin reads, fetched together for the page (three queries, not three a row).
        java.util.Map<UUID, com.housingplatform.identity.domain.User> buyers =
                new java.util.HashMap<>();
        userRepository
                .findAllById(ids(page, LoanApplication::getBuyerId))
                .forEach(u -> buyers.put(u.getId(), u));
        java.util.Map<UUID, String> banks = new java.util.HashMap<>();
        organizationRepository
                .findAllById(ids(page, LoanApplication::getBankId))
                .forEach(o -> banks.put(o.getId(), o.getName()));
        java.util.Map<UUID, String> properties = new java.util.HashMap<>();
        propertyRepository
                .findAllById(ids(page, LoanApplication::getPropertyId))
                .forEach(p -> properties.put(p.getId(), p.getTitle()));
        return com.housingplatform.shared.repository.TableQuery.describe(
                page.map(
                        application -> {
                            LoanApplicationResponse response =
                                    loanApplicationMapper.toResponse(application);
                            com.housingplatform.identity.domain.User buyer =
                                    buyers.get(application.getBuyerId());
                            if (buyer != null) {
                                response.setApplicantName(
                                        java.util.stream.Stream.of(
                                                        buyer.getFirstName(), buyer.getLastName())
                                                .filter(java.util.Objects::nonNull)
                                                .collect(Collectors.joining(" "))
                                                .trim());
                                response.setApplicantEmail(buyer.getEmail());
                            }
                            response.setBankName(banks.get(application.getBankId()));
                            response.setPropertyTitle(properties.get(application.getPropertyId()));
                            return response;
                        }),
                LoanApplication.class);
    }

    private static java.util.Set<UUID> ids(
            org.springframework.data.domain.Page<LoanApplication> page,
            java.util.function.Function<LoanApplication, UUID> id) {
        return page.getContent().stream()
                .map(id)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
    }
}
