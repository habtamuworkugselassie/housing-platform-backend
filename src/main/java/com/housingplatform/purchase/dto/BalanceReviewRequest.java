package com.housingplatform.purchase.dto;

import org.springframework.web.bind.annotation.*;

public record BalanceReviewRequest(boolean approve, String note) {}
