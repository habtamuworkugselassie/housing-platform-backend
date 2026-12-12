package com.housingplatform.purchase.dto;

import java.math.BigDecimal;

public record FeeRates(BigDecimal markupPercent, BigDecimal vatRate) {}
