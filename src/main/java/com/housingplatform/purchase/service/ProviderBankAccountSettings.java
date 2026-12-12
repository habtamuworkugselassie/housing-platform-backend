package com.housingplatform.purchase.service;

import com.housingplatform.purchase.dto.PurchaseBalanceResponse.BankAccount;

/** The provider's bank account buyers transfer the balance to; set by admins (site_settings). */
public interface ProviderBankAccountSettings {

    /** Null until at least the bank name and account number are set. */
    BankAccount get();

    BankAccount set(BankAccount account);
}
