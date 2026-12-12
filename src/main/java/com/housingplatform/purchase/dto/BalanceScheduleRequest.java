package com.housingplatform.purchase.dto;

import java.util.List;
import org.springframework.web.bind.annotation.*;

public record BalanceScheduleRequest(List<InstalmentLine> instalments) {}
