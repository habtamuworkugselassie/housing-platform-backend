package com.housingplatform.purchase.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;

/** Birr per USD for deposits paid in USD by international card; null turns USD off. */
public record UsdRate(
        @DecimalMin(value = "1", message = "The rate must be at least 1 birr per USD")
                @DecimalMax(value = "100000", message = "The rate looks too high")
                BigDecimal etbPerUsd) {}
