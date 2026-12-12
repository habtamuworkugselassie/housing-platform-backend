package com.housingplatform.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.purchase.dto.CancellationOutcome;
import com.housingplatform.purchase.dto.CancellationTerms;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class SaleCancellationPolicyTest {

    private static final LocalDateTime ACCEPTED = LocalDateTime.of(2026, 12, 1, 10, 0);
    private static final CancellationTerms TERMS = new CancellationTerms(new BigDecimal("70"), 3);

    @Test
    void aBuyerWhoCancelsBeforeTheSellerAcceptsGetsEverythingBack() {
        CancellationOutcome o =
                SaleCancellationPolicy.buyerCancels(
                        new BigDecimal("1200"), null, ACCEPTED.plusDays(30), TERMS);
        assertThat(o.basis()).isEqualTo(CancellationOutcome.Basis.BEFORE_ACCEPTANCE);
        assertThat(o.refundAmount()).isEqualByComparingTo("1200");
        assertThat(o.retainedAmount()).isEqualByComparingTo("0");
        assertThat(o.full()).isTrue();
    }

    @Test
    void insideTheCoolingOffPeriodTheRefundIsFull() {
        CancellationOutcome o =
                SaleCancellationPolicy.buyerCancels(
                        new BigDecimal("1200"), ACCEPTED, ACCEPTED.plusDays(3), TERMS);
        assertThat(o.basis()).isEqualTo(CancellationOutcome.Basis.COOLING_OFF);
        assertThat(o.refundAmount()).isEqualByComparingTo("1200");
        assertThat(o.coolingOffEndsAt()).isEqualTo(ACCEPTED.plusDays(3));
    }

    @Test
    void afterTheCoolingOffPeriodOnlyTheConfiguredPercentageGoesBack() {
        CancellationOutcome o =
                SaleCancellationPolicy.buyerCancels(
                        new BigDecimal("1200"),
                        ACCEPTED,
                        ACCEPTED.plusDays(3).plusSeconds(1),
                        TERMS);
        assertThat(o.basis()).isEqualTo(CancellationOutcome.Basis.AFTER_COOLING_OFF);
        assertThat(o.refundPercent()).isEqualByComparingTo("70");
        assertThat(o.refundAmount()).isEqualByComparingTo("840.00");
        assertThat(o.retainedAmount()).isEqualByComparingTo("360.00");
        assertThat(o.full()).isFalse();
    }

    @Test
    void withNoCoolingOffPeriodThePercentageAppliesFromAcceptance() {
        CancellationOutcome o =
                SaleCancellationPolicy.buyerCancels(
                        new BigDecimal("999.99"),
                        ACCEPTED,
                        ACCEPTED,
                        new CancellationTerms(new BigDecimal("90"), 0));
        assertThat(o.basis()).isEqualTo(CancellationOutcome.Basis.AFTER_COOLING_OFF);
        assertThat(o.refundAmount()).isEqualByComparingTo("899.99");
        assertThat(o.retainedAmount()).isEqualByComparingTo("100.00");
        assertThat(o.coolingOffEndsAt()).isNull();
    }

    @Test
    void zeroPercentKeepsEverythingAndAHundredKeepsNothing() {
        LocalDateTime late = ACCEPTED.plusDays(30);
        assertThat(
                        SaleCancellationPolicy.buyerCancels(
                                        new BigDecimal("500"),
                                        ACCEPTED,
                                        late,
                                        new CancellationTerms(BigDecimal.ZERO, 3))
                                .refundAmount())
                .isEqualByComparingTo("0");
        assertThat(
                        SaleCancellationPolicy.buyerCancels(
                                        new BigDecimal("500"),
                                        ACCEPTED,
                                        late,
                                        new CancellationTerms(new BigDecimal("100"), 3))
                                .full())
                .isTrue();
    }

    @Test
    void nothingPaidMeansNothingToRefundOrKeep() {
        CancellationOutcome o =
                SaleCancellationPolicy.buyerCancels(null, ACCEPTED, ACCEPTED.plusDays(9), TERMS);
        assertThat(o.basis()).isEqualTo(CancellationOutcome.Basis.NOTHING_PAID);
        assertThat(o.refundAmount()).isEqualByComparingTo("0");
    }

    @Test
    void aSellerCancellationIsAlwaysAFullRefund() {
        CancellationOutcome o =
                SaleCancellationPolicy.full(
                        new BigDecimal("1200"), CancellationOutcome.Basis.SELLER_CANCELLED);
        assertThat(o.refundAmount()).isEqualByComparingTo("1200");
        assertThat(o.refundPercent()).isEqualByComparingTo("100");
    }
}
