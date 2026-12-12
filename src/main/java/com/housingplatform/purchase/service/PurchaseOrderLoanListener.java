package com.housingplatform.purchase.service;

import com.housingplatform.loan.dto.LoanApplicationEvents.LoanApplicationStatusChangedEvent;

/** Keeps a financed purchase order in step with the bank's decisions on its loan application. */
public interface PurchaseOrderLoanListener {

    void onLoanStatusChanged(LoanApplicationStatusChangedEvent event);
}
