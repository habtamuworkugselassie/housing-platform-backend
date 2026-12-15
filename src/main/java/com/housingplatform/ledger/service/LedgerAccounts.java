package com.housingplatform.ledger.service;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.shared.domain.Currency;
import java.util.UUID;

/** Opens an owner's account, and a sale's operation, the first time money is posted to them. */
public interface LedgerAccounts {

    /**
     * The id of the owner's account for this code and currency, opened if it does not exist. The
     * account is opened in its own database transaction so that two postings opening the same
     * account at once cannot fail each other.
     */
    UUID idOf(AccountCode code, LedgerParty owner, Currency currency);

    /**
     * The id of the operation for this sale or deal, opened if it does not exist. Opened in its own
     * database transaction, like an account, for the same reason.
     */
    UUID operationIdOf(LedgerOperationRef operation, LedgerParty buyer, LedgerParty seller);
}
