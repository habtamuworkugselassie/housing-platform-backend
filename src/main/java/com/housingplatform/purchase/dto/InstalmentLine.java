package com.housingplatform.purchase.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InstalmentLine(String label, BigDecimal amount, LocalDate dueDate) {}
