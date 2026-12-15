package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.LinkType;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * A record the operation's money concerns.
 *
 * @param label the record's name now
 * @param amount its share of the operation's value, where known (an order line's total)
 */
public record LedgerLinkRef(LinkType type, UUID refId, String label, BigDecimal amount) {

    public static LedgerLinkRef of(LinkType type, UUID refId, String label) {
        return new LedgerLinkRef(type, refId, label, null);
    }
}
