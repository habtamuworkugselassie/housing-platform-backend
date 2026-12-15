# Ethio Build Connect: backend

Spring Boot 3.2, PostgreSQL with Flyway. Deployed to production on every merge to `main`.

## Things that have gone wrong before

- **Tests run on H2 with `ddl-auto`, production runs the Flyway schema.** They differ: production has
  constraints and legacy columns the entities do not show (for example `properties.price` NOT NULL,
  `chk_properties_price`, the `unique_org_sponsorship_live` index). A change that writes data must also
  be run against a Postgres built from the migrations before it is called done.
- **The frontend's nginx serves `/api/v1/uploads/` from disk.** Files the application stores belong
  there, through `MediaStorageService`, at `/api/v1/uploads/{organizations|listings|properties}/{id}/{uuid}.ext`.

## Money and the ledger

Read `docs/LEDGER.md` before touching anything that is paid, refunded, waived or settled.

- **Every change to money's state is reported to the ledger** through the module's ledger book
  (`*LedgerBookImpl`), with the operation it belongs to, a purpose, and links to the records it
  concerns (property, listing, tender). A new status goes into `LedgerCoverageTest`.
- The ledger is append-only and independent: no update, no delete, no import of another module.
  Other modules use only `ledger.service.Ledger`, `LedgerBookSource`, `LedgerJournalService` and
  `ledger.dto`.
- Money entered by hand goes through a finance entry that a second person approves.
- A bank transfer is taken as sent to the seller unless the buyer says it went to the platform's
  account (`TransferRecipient`). Only an admin confirms one sent to the platform.
- What a seller is owed is read from the ledger (`PayoutLimits`), never typed, and a payout cannot
  exceed it.

## Seed data (the confirmed sponsors list)

The owner's rules for `ConfirmedSponsorSeedServiceImpl` and `seed/confirmed-sponsors.json`:

- **A fix for the seed stays in the seeding code.** No migration and no change to the main services
  unless the owner asks for one.
- **Loading the list again updates what is there.** Production already holds the sponsors; a load must
  never fail or duplicate because a record exists.
- A load sends **no email**.
- Seeded organizations are complete: logo, photos, offers, properties (a missing price is ETB 1, the
  smallest the price check allows), an approved sponsorship application and reservation, a primary
  user with the default password, the four documents (placeholders, approved) and the four
  registration numbers (placeholders until the real ones are in the list), so the company shows as
  **fully verified**.
- Seeded pictures and documents are stored in the uploads folder like any upload.

## How to work here

- **Research before changing**, and reuse what exists: if a service already does it, call it.
- Run `mvn spotless:apply` and the affected tests before pushing.
- Do not open a pull request unless asked, and never merge one: the owner merges.
- Do not send email to a partner or a bank from a test, a seed or a script.
- Releases: see `docs/RELEASING.md`.
