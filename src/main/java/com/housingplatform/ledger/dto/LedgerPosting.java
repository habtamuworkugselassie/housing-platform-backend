package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

/**
 * A fact about money, reported by the module it happened in. The module says what happened; which
 * accounts move is the ledger's business.
 *
 * @param type one of {@link LedgerTypes}
 * @param purpose what the money is for; the fee, tax and retained lines get their own
 * @param operation the sale or deal it belongs to
 * @param links the records that sale concerns; each is linked to the operation once
 * @param idempotencyKey the same fact reported twice is recorded once; build it from the source
 *     record's id and the event, for example {@code PROPERTY_DEPOSIT:<id>:RECEIVED}
 * @param amount the whole amount of the transaction, positive
 * @param taxAmount the VAT inside {@code amount}, for a fee
 * @param feeAmount the platform's fee inside {@code amount}, VAT included, for a completed sale
 * @param goodsVatAmount the seller's own VAT inside {@code amount}; reported, not posted apart
 * @param baseAmount the amount in the currency the price was set in, when paid in another
 * @param baseCurrency that currency
 * @param exchangeRate the rate used between the two
 * @param manualLines the items of an entry finance wrote by hand
 * @param retainedAmount the part of {@code amount} that is kept, for a refund that is not in full
 * @param directAmount the part of {@code amount} the seller already collected directly
 * @param sourceType what the money was for, for example PROPERTY_DEPOSIT
 * @param sourceId the id of that record
 * @param orderReference the order or reservation number a person would search for
 * @param channel where the money physically went; null when no cash moved
 * @param provider the payment provider, for {@link MoneyChannel#GATEWAY}
 * @param externalReference the provider's or the bank's reference
 * @param payer who the money came from (the buyer)
 * @param payee who it is for (the seller)
 * @param occurredAt when the money moved; null for now
 * @param actorUserId who caused it; null takes the signed-in person, if any
 */
@Builder(toBuilder = true)
public record LedgerPosting(
        String type,
        EntryPurpose purpose,
        LedgerOperationRef operation,
        List<LedgerLinkRef> links,
        String idempotencyKey,
        BigDecimal amount,
        Currency currency,
        BigDecimal taxAmount,
        BigDecimal feeAmount,
        BigDecimal retainedAmount,
        BigDecimal directAmount,
        BigDecimal goodsVatAmount,
        BigDecimal baseAmount,
        Currency baseCurrency,
        BigDecimal exchangeRate,
        List<LedgerLine> manualLines,
        String sourceType,
        UUID sourceId,
        String orderReference,
        MoneyChannel channel,
        String provider,
        String externalReference,
        LedgerParty payer,
        LedgerParty payee,
        String description,
        LocalDateTime occurredAt,
        UUID actorUserId) {

    public BigDecimal tax() {
        return taxAmount == null ? BigDecimal.ZERO : taxAmount;
    }

    public BigDecimal fee() {
        return feeAmount == null ? BigDecimal.ZERO : feeAmount;
    }

    public BigDecimal retained() {
        return retainedAmount == null ? BigDecimal.ZERO : retainedAmount;
    }

    public BigDecimal direct() {
        return directAmount == null ? BigDecimal.ZERO : directAmount;
    }
}
