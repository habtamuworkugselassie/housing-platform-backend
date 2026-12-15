package com.housingplatform.ledger.api;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.dto.LedgerAccountResponse;
import com.housingplatform.ledger.dto.LedgerFilter;
import com.housingplatform.ledger.dto.LedgerItemResponse;
import com.housingplatform.ledger.dto.LedgerOperationResponse;
import com.housingplatform.ledger.dto.LedgerTransactionResponse;
import com.housingplatform.ledger.dto.LedgerTypeResponse;
import com.housingplatform.ledger.dto.LinkSummaryResponse;
import com.housingplatform.ledger.dto.PurposeSummaryResponse;
import com.housingplatform.ledger.dto.TrialBalanceResponse;
import com.housingplatform.ledger.service.LedgerQueryService;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The books, for a super admin or a finance admin: every transaction, the accounts and the trial
 * balance. Nothing here edits a transaction; a wrong one is reversed through a finance entry that a
 * second person approves.
 */
@RestController
@RequestMapping("/api/v1/admin/ledger")
@Tag(name = "Admin - Ledger")
@AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
@RequiredArgsConstructor
public class LedgerController {

    private final LedgerQueryService query;

    @GetMapping("/transactions")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Transaction history, newest first")
    public ResponseEntity<Page<LedgerTransactionResponse>> transactions(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate to,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) EntryPurpose purpose,
            @RequestParam(required = false) String sourceType,
            @RequestParam(required = false) MoneyChannel channel,
            @RequestParam(required = false) Currency currency,
            @RequestParam(required = false) AccountCode accountCode,
            @RequestParam(required = false) UUID partyId,
            @RequestParam(required = false) UUID operationId,
            @RequestParam(required = false) LinkType linkType,
            @RequestParam(required = false) UUID linkId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 25) Pageable pageable) {
        return ResponseEntity.ok(
                query.transactions(
                        new LedgerFilter(
                                from,
                                to,
                                type,
                                purpose,
                                sourceType,
                                channel,
                                currency,
                                accountCode,
                                partyId,
                                operationId,
                                linkType,
                                linkId,
                                q),
                        pageable));
    }

    @GetMapping("/transactions/{id}")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "One transaction with its debit and credit items")
    public ResponseEntity<LedgerTransactionResponse> transaction(@PathVariable UUID id) {
        return ResponseEntity.ok(query.transaction(id));
    }

    @GetMapping("/accounts")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Every account and its balance")
    public ResponseEntity<List<LedgerAccountResponse>> accounts() {
        return ResponseEntity.ok(query.accounts());
    }

    @GetMapping("/accounts/{id}/statement")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "The items posted to one account, newest first")
    public ResponseEntity<Page<LedgerItemResponse>> statement(
            @PathVariable UUID id, @PageableDefault(size = 25) Pageable pageable) {
        return ResponseEntity.ok(query.statement(id, pageable));
    }

    @GetMapping("/trial-balance")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "Totals per account code; debits equal credits while the books are sound")
    public ResponseEntity<List<TrialBalanceResponse>> trialBalance() {
        return ResponseEntity.ok(query.trialBalance());
    }

    @GetMapping("/types")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "The transaction types, for a filter")
    public ResponseEntity<List<LedgerTypeResponse>> types() {
        return ResponseEntity.ok(query.types());
    }

    @GetMapping("/by-purpose")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(
            summary = "Totals per purpose and account",
            description =
                    "Reservation deposits, purchases, marketplace orders, sponsorship, service"
                            + " fees, VAT and retained shares, each on the accounts they touched.")
    public ResponseEntity<List<PurposeSummaryResponse>> byPurpose() {
        return ResponseEntity.ok(query.byPurpose());
    }

    @GetMapping("/operations/{id}")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(summary = "A sale or deal: what it concerns and every transaction recorded for it")
    public ResponseEntity<LedgerOperationResponse> operation(@PathVariable UUID id) {
        return ResponseEntity.ok(query.operation(id));
    }

    @GetMapping("/links/{type}/{refId}")
    @AuthPolicyScope(AuthPolicyScope.Policy.FINANCE_SECURED)
    @Operation(
            summary = "The money of one property, listing, tender or other linked record",
            description = "The sales it took part in, and what was posted for them by purpose.")
    public ResponseEntity<LinkSummaryResponse> linkSummary(
            @PathVariable LinkType type, @PathVariable UUID refId) {
        return ResponseEntity.ok(query.linkSummary(type, refId));
    }
}
