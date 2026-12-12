package com.housingplatform.purchase.dto;

import com.housingplatform.purchase.domain.PurchaseBalancePayment;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.*;

public record BalanceRecordRequest(
        BigDecimal amount,
        String reference,
        LocalDate paidOn,
        String note,
        PurchaseBalancePayment.Purpose purpose) {}
