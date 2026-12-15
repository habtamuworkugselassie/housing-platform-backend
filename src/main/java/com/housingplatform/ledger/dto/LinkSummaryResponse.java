package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.LinkType;
import java.util.List;
import java.util.UUID;

/**
 * The money of one property, listing, tender or other linked record: the sales it took part in and
 * what was posted for them, by purpose and account.
 *
 * @param operations the sales or deals that concern it (without their transactions)
 */
public record LinkSummaryResponse(
        LinkType type,
        String typeTitle,
        UUID refId,
        String label,
        List<LedgerOperationResponse> operations,
        List<PurposeSummaryResponse> totals) {}
