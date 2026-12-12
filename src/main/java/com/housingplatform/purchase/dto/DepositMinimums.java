package com.housingplatform.purchase.dto;

import java.math.BigDecimal;

/** The least a deposit may be, per currency. Zero means no minimum: the percentage alone. */
public record DepositMinimums(BigDecimal minEtb, BigDecimal minUsd) {}
