package com.housingplatform.market.dto;

import com.housingplatform.market.domain.MarketListing;
import java.math.BigDecimal;
import java.util.UUID;

/** One line of a project order: the listing, how much, and the bill line it serves. */
public record ProjectLine(MarketListing listing, BigDecimal quantity, UUID boqItemId) {}
