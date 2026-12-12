package com.housingplatform.purchase.dto;

import java.math.BigDecimal;

public record OnlineLimits(BigDecimal maxEtb, BigDecimal maxUsd) {}
