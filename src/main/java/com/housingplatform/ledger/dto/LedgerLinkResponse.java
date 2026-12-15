package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.LinkType;
import java.math.BigDecimal;
import java.util.UUID;

/** A record an operation's money concerns. */
public record LedgerLinkResponse(
        LinkType type, String typeTitle, UUID refId, String label, BigDecimal amount) {}
