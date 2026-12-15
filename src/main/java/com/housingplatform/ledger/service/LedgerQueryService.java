package com.housingplatform.ledger.service;

import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.dto.LedgerAccountResponse;
import com.housingplatform.ledger.dto.LedgerFilter;
import com.housingplatform.ledger.dto.LedgerItemResponse;
import com.housingplatform.ledger.dto.LedgerOperationResponse;
import com.housingplatform.ledger.dto.LedgerTransactionResponse;
import com.housingplatform.ledger.dto.LedgerTypeResponse;
import com.housingplatform.ledger.dto.LinkSummaryResponse;
import com.housingplatform.ledger.dto.PurposeSummaryResponse;
import com.housingplatform.ledger.dto.TrialBalanceResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Reading the books: the transaction history, the accounts and the trial balance. */
public interface LedgerQueryService {

    /** Newest first. */
    Page<LedgerTransactionResponse> transactions(LedgerFilter filter, Pageable pageable);

    /** One transaction with its debit and credit items. */
    LedgerTransactionResponse transaction(UUID id);

    List<LedgerAccountResponse> accounts();

    /** The items posted to one account, newest first, each with its transaction. */
    Page<LedgerItemResponse> statement(UUID accountId, Pageable pageable);

    /** One per currency that has accounts. */
    List<TrialBalanceResponse> trialBalance();

    List<LedgerTypeResponse> types();

    /** What was posted for each purpose, by account. */
    List<PurposeSummaryResponse> byPurpose();

    /** A sale or deal with its links and all its transactions. */
    LedgerOperationResponse operation(UUID operationId);

    /** The money of one linked record: a property, a listing, a tender. */
    LinkSummaryResponse linkSummary(LinkType type, UUID refId);
}
