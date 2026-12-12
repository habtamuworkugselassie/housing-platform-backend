package com.housingplatform.purchase.config;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Reservation deposit the buyer pays to the provider once the seller accepts the order. A
 * percentage of the listed price, clamped per currency. Disabled → orders skip the deposit.
 */
@Component
@ConfigurationProperties(prefix = "purchase.deposit")
@Getter
@Setter
public class PurchaseDepositProperties {

    private boolean enabled = true;

    /** Percent of the listed price, e.g. 1 = 1 %. */
    private BigDecimal percent = new BigDecimal("1");

    /** No floor by default: the deposit is the percentage of the price, whatever the price. */
    private BigDecimal minEtb = BigDecimal.ZERO;

    private BigDecimal maxEtb = new BigDecimal("250000");
    private BigDecimal minUsd = BigDecimal.ZERO;
    private BigDecimal maxUsd = new BigDecimal("2500");

    /** Days after the deposit is issued until it is due. */
    private int dueDays = 3;

    /**
     * Birr per US dollar for buyers who pay an ETB deposit in USD by international card. Unset
     * (null) turns the USD option off; there is deliberately no built-in rate.
     */
    private BigDecimal etbPerUsd;
}
