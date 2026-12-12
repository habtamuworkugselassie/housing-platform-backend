package com.housingplatform.purchase.dto;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.purchase.domain.PurchaseBalancePayment;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.*;

public record BalanceOnlineRequest(
        BigDecimal amount, PaymentChannel paymentMethod, PurchaseBalancePayment.Purpose purpose) {}
