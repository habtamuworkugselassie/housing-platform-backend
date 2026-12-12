package com.housingplatform.purchase.service;

import com.housingplatform.purchase.dto.DepositMinimums;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;

/** How much reservation deposit an order owes: a percentage of the price, clamped per currency. */
public interface DepositPolicy {

    boolean isEnabled();

    BigDecimal amountFor(BigDecimal listedPrice, Currency currency);

    /** The minimum in force: what an admin set, else the configured value, never below zero. */
    DepositMinimums minimums();

    /** Sets the minimum deposit; zero or empty means none, so only the percentage applies. */
    DepositMinimums setAdminMinimums(BigDecimal minEtb, BigDecimal minUsd);

    int dueDays();

    /** Birr per USD for paying an ETB deposit in USD; null when that option is off. */
    BigDecimal etbPerUsd();

    /** Sets (or with null clears) the admin rate; the configured one applies when cleared. */
    void setAdminEtbPerUsd(BigDecimal rate);

    /** The USD amount for an ETB deposit at the configured rate, to the cent (half up). */
    BigDecimal toUsd(BigDecimal etbAmount);
}
