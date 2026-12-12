package com.housingplatform.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.purchase.config.PurchaseDepositProperties;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class DepositPolicyTest {

    private final DepositPolicy policy = new DepositPolicy(new PurchaseDepositProperties());

    @Test
    void onePercentOfThePriceWithinTheEtbBand() {
        assertThat(policy.amountFor(new BigDecimal("8500000"), Currency.ETB))
                .isEqualByComparingTo("85000.00");
    }

    @Test
    void aLowPricePaysOnePercentWithNoMinimum() {
        assertThat(policy.amountFor(new BigDecimal("100000"), Currency.ETB))
                .isEqualByComparingTo("1000.00");
        assertThat(policy.amountFor(new BigDecimal("5000"), Currency.USD))
                .isEqualByComparingTo("50.00");
    }

    @Test
    void aConfiguredMinimumStillApplies() {
        PurchaseDepositProperties props = new PurchaseDepositProperties();
        props.setMinEtb(new BigDecimal("5000"));
        assertThat(new DepositPolicy(props).amountFor(new BigDecimal("100000"), Currency.ETB))
                .isEqualByComparingTo("5000.00");
    }

    @Test
    void clampsToTheMaximumPerCurrency() {
        assertThat(policy.amountFor(new BigDecimal("90000000"), Currency.ETB))
                .isEqualByComparingTo("250000.00");
        assertThat(policy.amountFor(new BigDecimal("150000"), Currency.USD))
                .isEqualByComparingTo("1500.00");
        assertThat(policy.amountFor(new BigDecimal("900000"), Currency.USD))
                .isEqualByComparingTo("2500.00");
    }

    @Test
    void neverExceedsThePriceItself() {
        // Only a configured minimum can push the deposit above a tiny price.
        PurchaseDepositProperties props = new PurchaseDepositProperties();
        props.setMinEtb(new BigDecimal("5000"));
        assertThat(new DepositPolicy(props).amountFor(new BigDecimal("3000"), Currency.ETB))
                .isEqualByComparingTo("3000.00");
        assertThat(policy.amountFor(new BigDecimal("3000"), Currency.ETB))
                .isEqualByComparingTo("30.00");
    }

    @Test
    void honoursConfiguration() {
        PurchaseDepositProperties props = new PurchaseDepositProperties();
        props.setPercent(new BigDecimal("2.5"));
        props.setMaxEtb(new BigDecimal("1000000"));
        props.setDueDays(7);
        props.setEnabled(false);
        DepositPolicy custom = new DepositPolicy(props);
        assertThat(custom.amountFor(new BigDecimal("8500000"), Currency.ETB))
                .isEqualByComparingTo("212500.00");
        assertThat(custom.dueDays()).isEqualTo(7);
        assertThat(custom.isEnabled()).isFalse();
    }

    /** What an admin sets in the console wins over the configured minimum, in both directions. */
    @Test
    void anAdminSetMinimumAppliesAndZeroLeavesOnlyThePercentage() {
        java.util.Map<String, com.housingplatform.shared.domain.SiteSetting> store =
                new java.util.HashMap<>();
        com.housingplatform.shared.repository.SiteSettingRepository settings =
                org.mockito.Mockito.mock(
                        com.housingplatform.shared.repository.SiteSettingRepository.class);
        org.mockito.Mockito.when(settings.findById(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(
                        inv ->
                                java.util.Optional.ofNullable(
                                        store.get(inv.<String>getArgument(0))));
        org.mockito.Mockito.when(
                        settings.save(
                                org.mockito.ArgumentMatchers.any(
                                        com.housingplatform.shared.domain.SiteSetting.class)))
                .thenAnswer(
                        inv -> {
                            com.housingplatform.shared.domain.SiteSetting s = inv.getArgument(0);
                            store.put(s.getSettingKey(), s);
                            return s;
                        });
        PurchaseDepositProperties props = new PurchaseDepositProperties();
        props.setMinEtb(new BigDecimal("5000"));
        DepositPolicy admin = new DepositPolicy(props);
        admin.setSiteSettings(settings);

        // Nothing set in the console yet: the configured minimum applies.
        assertThat(admin.amountFor(new BigDecimal("100000"), Currency.ETB))
                .isEqualByComparingTo("5000.00");

        assertThat(admin.setAdminMinimums(new BigDecimal("2000"), null).minEtb())
                .isEqualByComparingTo("2000");
        assertThat(admin.amountFor(new BigDecimal("100000"), Currency.ETB))
                .isEqualByComparingTo("2000.00");
        // Above the minimum the percentage is untouched.
        assertThat(admin.amountFor(new BigDecimal("8500000"), Currency.ETB))
                .isEqualByComparingTo("85000.00");

        // Zero removes the minimum, and the configured 5,000 does not come back.
        assertThat(admin.setAdminMinimums(BigDecimal.ZERO, BigDecimal.ZERO).minEtb())
                .isEqualByComparingTo("0");
        assertThat(admin.amountFor(new BigDecimal("100000"), Currency.ETB))
                .isEqualByComparingTo("1000.00");
    }
}
