package com.housingplatform.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PurchaseDeposit;
import com.housingplatform.purchase.service.impl.PurchaseOrderNotificationListenerImpl;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The notice both sides get when a property order is cancelled. */
class PurchaseCancellationNoticeTest {

    private static PropertyPurchaseOrder order(PropertyPurchaseOrder.Party by, String refund) {
        PropertyPurchaseOrder o = PropertyPurchaseOrder.builder().orderNumber("PPO-1").build();
        o.setCancelledBy(by);
        o.setCancellationReason("Changed plans");
        BigDecimal amount = new BigDecimal("1200.00");
        PurchaseDeposit d =
                PurchaseDeposit.builder()
                        .purchaseOrder(o)
                        .amount(amount)
                        .currency(Currency.ETB)
                        .status(PurchaseDeposit.DepositStatus.REFUND_PENDING)
                        .build();
        d.setRefundAmount(new BigDecimal(refund));
        d.setRetainedAmount(amount.subtract(new BigDecimal(refund)));
        o.setDeposit(d);
        return o;
    }

    @Test
    void aBuyerCancellationStatesWhatIsRefundedUnderTheTerms() {
        assertThat(
                        PurchaseOrderNotificationListenerImpl.cancellationNotice(
                                order(PropertyPurchaseOrder.Party.BUYER, "840.00")))
                .contains("The buyer cancelled")
                .contains("Reason: Changed plans.")
                .contains("Of the 1200.00 ETB deposit, 840.00 ETB is refunded");
    }

    @Test
    void aSellerWithdrawalStatesAFullRefund() {
        assertThat(
                        PurchaseOrderNotificationListenerImpl.cancellationNotice(
                                order(PropertyPurchaseOrder.Party.SELLER, "1200.00")))
                .contains("The seller withdrew")
                .contains("deposit of 1200.00 ETB is refunded in full");
    }
}
