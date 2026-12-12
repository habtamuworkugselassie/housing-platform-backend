package com.housingplatform.property.dto;

import java.time.Instant;

public record MarketStatisticsSnapshot(Instant computedAt, MarketStatisticsResponse payload) {}
