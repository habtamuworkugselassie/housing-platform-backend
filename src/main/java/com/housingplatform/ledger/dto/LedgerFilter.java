package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.shared.domain.Currency;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What to show of the transaction history; every field is optional.
 *
 * @param q part of a ledger reference, an order number, an outside reference or a party's name
 * @param purpose only transactions with an item for this purpose, so VAT finds every transaction
 *     that carried tax
 * @param accountCode only transactions with an item on this account code
 * @param linkType with {@code linkId}: only transactions of sales that concern this property,
 *     listing, tender or other linked record
 * @param partyId only transactions this buyer or seller is the payer or the payee of
 */
public record LedgerFilter(
        LocalDate from,
        LocalDate to,
        String type,
        EntryPurpose purpose,
        String sourceType,
        MoneyChannel channel,
        Currency currency,
        AccountCode accountCode,
        UUID partyId,
        UUID operationId,
        LinkType linkType,
        UUID linkId,
        String q) {}
