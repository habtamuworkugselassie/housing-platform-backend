# The ledger

Every movement of money the platform knows about is a transaction with debit and credit items that
balance. The ledger is the module `com.housingplatform.ledger`. It imports nothing from the other
modules; they report to it through `ledger.service.Ledger` and the records in `ledger.dto`
(`LedgerBoundaryTest` holds both sides to that).

## Three levels

| Level | Table | What it is |
|---|---|---|
| Operation | `ledger_operations` | The sale or deal: one property order, marketplace order, sponsorship reservation, tender, loan, or a group of finance entries. |
| Transaction | `ledger_transactions` | One thing that happened to money, with a **type** (what happened) and a **purpose** (what for). |
| Item | `ledger_transaction_items` | One debit or credit to one account, with its own purpose, and the account's balance after it. |

`ledger_links` ties an operation to the records it concerns: the property and its building, each
listing on an order with that line's total, the tender and the winning bid, the package and booths,
the loan application. A new kind of record is a new `LinkType` value and nothing else.

Transactions, items and links are written once. The database refuses an update or a delete, and
refuses a transaction whose debits and credits differ. A mistake is corrected by a reversal.

## Chart of accounts (`AccountCode`)

| No. | Account | Kind | One per |
|---|---|---|---|
| 1010 | Payment provider clearing | Asset | provider |
| 1020 | Platform bank account | Asset | platform |
| 1030 | Collected directly by the seller | Asset | seller |
| 2010 | Customer funds held | Liability | buyer |
| 2020 | Refunds payable | Liability | buyer |
| 2030 | Payable to sellers | Liability | seller |
| 2040 | VAT payable | Liability | platform |
| 2050 | Retained on cancellation | Liability | platform |
| 4010 | Service fee income | Income | platform |
| 4020 | Sponsorship and booth income | Income | platform |
| 4030 | Cancellation income | Income | platform |
| 5010 | Payment provider charges | Expense | platform |
| 5090 | Adjustments | Expense | platform |
| 9010 / 9020 | Commitments and waivers, and its contra | Memo | platform |

The memo accounts hold things that have a value and move no money. They always cancel out and are
left out of the trial balance totals.

## Transaction types (`ledger/type`, one class each)

| Family | Type | Debit → Credit |
|---|---|---|
| Money received | `FUNDS_RECEIVED` | cash → customer funds held |
| | `FEE_RECEIVED` | cash → service fee income, VAT payable |
| | `SPONSORSHIP_RECEIVED` | cash → sponsorship income (, VAT payable) |
| | `FINANCED_BY_BANK` | collected by seller → customer funds held |
| Refunds | `REFUND_OWED` | customer funds held → refunds payable, retained on cancellation |
| | `REFUND_OWED_BY_SELLER` | payable to seller → refunds payable |
| | `FEE_REFUND_OWED` | service fee income, VAT payable → refunds payable |
| | `REFUND_SENT` | refunds payable → cash |
| Sale completed | `SALE_SETTLED` | customer funds held → payable to seller, fee income, VAT; then payable to seller → collected by seller for what the seller already has |
| Provider and bank | `PROVIDER_SETTLEMENT` | bank, provider charges → provider clearing |
| Money paid out | `SELLER_PAYOUT` | payable to seller → bank |
| | `VAT_REMITTED` | VAT payable → bank |
| | `RETAINED_RELEASED` | retained on cancellation → cancellation income, or payable to seller |
| Memo | `DEPOSIT_WAIVED`, `SPONSORSHIP_COMPLIMENTARY`, `TENDER_AWARDED`, `LOAN_APPROVED` | commitments → commitments contra |
| By finance | `MANUAL_JOURNAL` | the lines finance wrote |

"Cash" is the account of the channel the money moved through: provider clearing, the bank, or
collected by the seller (`MoneyChannel`).

## Who reports what

Each module has one "book" that turns its records into facts for the ledger. A book is state-based
and repeatable: `facts(record)` lists everything that is true now, each with an idempotency key, and
the ledger records a key once.

| Book | Operation | Facts |
|---|---|---|
| `PurchaseLedgerBookImpl` | Property sale | deposit received / waived / released / refunded; balance and fee payments; bank-financed share; settlement |
| `MarketLedgerBookImpl` | Marketplace order | payment; refund from held money or from the seller's proceeds; settlement with the platform fee |
| `ReservationLedgerBookImpl` | Sponsorship | online payments; complimentary package (memo); offline amounts proposed to finance |
| `TenderLedgerBookImpl` | Tender | award (memo) |
| `LoanLedgerBookImpl` | Bank loan | approval (memo) |

## Entries by finance

Money the platform cannot see for itself is entered under **Finance entries**: a provider's payout to
the bank, a payout to a seller, VAT paid over, a retained share released, a sponsorship payment
received offline, a manual entry, a reversal. One person prepares; a **different** person approves;
only then is it posted (`LedgerJournalService`, table `ledger_journal_requests`).

## Where a bank transfer went

A buyer who pays by bank transfer says whose account they sent it to (`TransferRecipient`, column
`paid_to` on `purchase_balance_payments` and `product_orders`):

| Sent to | Confirmed by | Recorded as |
|---|---|---|
| The seller (the default, and what a missing value means) | the seller, or an admin | `DIRECT_TO_SELLER`: the platform never held it. On completion the seller owes the platform its fee. |
| The platform's account | an admin only | `BANK_TRANSFER`: held in the platform's bank and owed to the seller on completion. |

The platform's own service fee can only be sent to the platform. The buyer is shown the seller's
account (their payout account, below) or the platform's (Settings), according to the choice.

## Paying sellers

What a seller is owed is never typed: it is the balance of their `SELLER_PAYABLE` account less
buyers' money they hold themselves (`COLLECTED_BY_SELLER`), read by `PayoutLimits`. Below zero means
the seller owes the platform.

- **Payouts to sellers** tab (`LedgerPayoutService`, `/admin/ledger/payouts`): every seller with
  money either way, what is waiting for approval, what can still be paid out, and their bank account.
- Finance sends the money from the bank, then records the payout with the bank's reference. It
  becomes a `SELLER_PAYOUT` finance entry: refused above what can be paid out, checked again at
  approval (a refund may have come in between), and posted when a second person approves.
- A seller sees the same figures, every sale and payout behind them, and sets the account they are
  paid to at `/workspace/marketplace/payouts` (`/api/v1/payouts/mine`, `/api/v1/payouts/account`, table
  `ledger_payout_accounts`). Other modules read that account through `ledger.service.PayoutAccounts`.

## How nothing is missed

1. `LedgerCoverageTest` lists every state of every paid thing with what the ledger holds for it. Its
   switches have no default: a new status does not compile until it is decided.
2. Every book is a `LedgerBookSource`. `LedgerIntegrityService` compares what the books say with what
   is recorded, each account's balance with its items, and debits with credits. It runs every night
   and from the **Integrity** tab; "Record what is missing" records the gaps (this is also how orders
   from before the ledger existed get in).
3. The database triggers: append-only, and balanced at commit.

## Adding to it

- **A new kind of money movement**: a class in `ledger/type` implementing `LedgerTransactionType`, a
  name in `LedgerTypes`, and the fact in the module's book. Add it to `LedgerCoverageTest`.
- **A new record to link to**: a value in `LinkType`, and the link in the book.
- **A new module that handles money**: a book implementing `LedgerBookSource`, called after each
  change to the money's state.

## Not recorded, on purpose

Collecting what a seller owes the platform (the fee on a sale they were paid for directly) is shown
but not yet collected or netted against later payouts beyond the balance itself.

Loan disbursement and repayment (between the bank and its customer), contract payments after a
tender award, and anything paid outside the platform that nobody entered.
