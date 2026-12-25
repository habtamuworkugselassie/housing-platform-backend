package com.housingplatform.loan.dto;

import com.housingplatform.loan.domain.LoanApplication;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoanApplicationResponse {
    private UUID id;
    private UUID buyerId;
    private UUID bankId;
    private UUID creditProductId;
    private UUID financingOfferId;
    private UUID propertyId;
    private BigDecimal requestedAmount;
    private Currency currency;
    private Integer requestedTenureMonths;
    private LoanApplication.LoanApplicationStatus status;
    private String purpose;
    private BigDecimal approvedAmount;
    private Currency approvedCurrency;
    private BigDecimal approvedInterestRate;
    private Integer approvedTenureMonths;
    private String rejectionReason;
    private String approvalNotes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // Who and what the application is about, by name: filled in the admin's list only.
    private String applicantName;
    private String applicantEmail;
    private String propertyTitle;
    private String bankName;
}
