package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.shared.domain.Currency;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

/**
 * An entry finance prepares. Which fields are needed depends on the kind; the service says what is
 * missing.
 *
 * @param feeAmount for a provider payout: what the provider kept, inside {@code amount}
 * @param partyType with {@code partyId} and {@code partyName}: the seller paid out to, the sponsor
 *     who paid, or the seller a retained share goes to
 * @param lines for a manual entry
 * @param targetTransactionId for a reversal
 * @param operation the sale it belongs to, when it belongs to one
 * @param requestKey set by a module that proposes entries itself, so one is proposed once
 */
@Builder
public record JournalRequestInput(
        @NotNull(message = "Say what kind of entry this is") JournalKind kind,
        BigDecimal amount,
        Currency currency,
        BigDecimal feeAmount,
        String provider,
        OwnerType partyType,
        UUID partyId,
        String partyName,
        @Size(max = 255, message = "Too long") String externalReference,
        LocalDate occurredOn,
        @Size(max = 1000, message = "Too long") String note,
        List<JournalLineInput> lines,
        UUID targetTransactionId,
        LedgerOperationRef operation,
        String requestKey) {}
