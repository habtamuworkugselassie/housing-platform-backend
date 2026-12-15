package com.housingplatform.ledger.dto;

import com.housingplatform.shared.domain.Currency;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A payout finance has sent, or is sending, to a seller.
 *
 * @param externalReference the bank's reference of the transfer
 */
public record PayoutRequestInput(
        @NotNull(message = "Choose the seller") UUID ownerId,
        @NotNull(message = "Choose the currency") Currency currency,
        @NotNull(message = "Enter the amount") @Positive(message = "Enter an amount above zero")
                BigDecimal amount,
        @NotBlank(message = "Give the bank reference of the transfer")
                @Size(max = 255, message = "Too long")
                String externalReference,
        LocalDate occurredOn,
        @Size(max = 1000, message = "Too long") String note) {}
