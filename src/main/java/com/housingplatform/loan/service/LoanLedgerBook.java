package com.housingplatform.loan.service;

import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.loan.domain.LoanApplication;
import java.util.List;

/**
 * Loans are disbursed and repaid between the bank and its customer, outside the platform. An
 * approval still has a value, which the ledger keeps as a memo entry linked to the loan application
 * and the property.
 */
public interface LoanLedgerBook {

    /** Records the approval once the loan is approved. Safe to call again. */
    void sync(LoanApplication application);

    List<LedgerPosting> facts(LoanApplication application);
}
