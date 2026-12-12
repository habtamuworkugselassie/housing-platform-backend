package com.housingplatform.purchase.service.impl;

import com.housingplatform.loan.dto.LoanApplicationEvents.LoanApplicationStatusChangedEvent;
import com.housingplatform.purchase.service.PurchaseOrderLoanListener;
import com.housingplatform.purchase.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** See {@link PurchaseOrderLoanListener}. */
@Component
@RequiredArgsConstructor
public class PurchaseOrderLoanListenerImpl implements PurchaseOrderLoanListener {

    private final PurchaseOrderService purchaseOrderService;

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onLoanStatusChanged(LoanApplicationStatusChangedEvent event) {
        purchaseOrderService.applyLoanApplicationStatus(
                event.loanApplicationId(), event.toStatus());
    }
}
