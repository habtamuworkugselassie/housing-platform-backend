package com.housingplatform.ledger.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The bank account a seller wants their payouts sent to. */
public record PayoutAccountInput(
        @NotBlank(message = "Enter the bank's name") @Size(max = 120, message = "Too long")
                String bankName,
        @Size(max = 160, message = "Too long") String accountName,
        @NotBlank(message = "Enter the account number") @Size(max = 64, message = "Too long")
                String accountNumber,
        @Size(max = 120, message = "Too long") String branch) {}
