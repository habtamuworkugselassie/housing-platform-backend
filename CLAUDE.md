# Ethio Build Connect: backend

Spring Boot 3.2, PostgreSQL with Flyway. Deployed to production on every merge to `main`.

One product in three repositories: this one, `housing-platform-frontend` (website) and
`housing_platform_mobile` (app). Most features touch all three; the server goes first. Each has a
`CLAUDE.md`; read the one of every repository you change.

## Before building anything

These exist because work was built twice or built the wrong way. They come before speed.

1. **Look for it first.** The table below says where things are. If a request sounds like something
   in it ("messages", "translations", "reports"), open that code before writing any. Say in two or
   three lines what exists and what is missing, then build only what is missing.
2. **Ask once when the request can be read two ways**, with the options and a recommendation, before
   writing code. Do not build one reading and rebuild it after a correction. A request that is
   clear is not a reason to ask.
3. **Nothing the owner may want to change is a list in code.** No list of fields, entities,
   endpoints, languages or record types. Read them from the entities (JPA metamodel) or from a
   setting an admin edits. A new entity or field must need no change elsewhere.
4. **Put code where its kind already lives.** No new top-level package under `com.housingplatform`
   without asking: admin-managed things go in `admin` (translations are there).
   **Every admin address (`/api/v1/admin/**`) is a controller in `admin.api`, always** (the owner,
   2026-12-25): the feature's module keeps its service, the admin module holds the controller that
   calls it. `AdminApiPlacementTest` fails on one anywhere else. The ledger's four controllers are
   the one exception, because `LedgerBoundaryTest` keeps the ledger closed to other modules.
5. **Do the whole job in one pass:** server, website, app, tests, the Amharic, the docs. State what
   was not done or not verified in the last lines of the reply.
6. **Keep it short.** No restating the request, no narrating steps. Run the tests of what changed
   while working and the full suite once before pushing.

## Where things already are

| Need | Use this, do not write another |
|---|---|
| The site's own text in Amharic | `admin` `UiTranslation*`: an admin types it; served at `/public/translations/{locale}`. A sentence no one translated is sent by the admin screen to `POST /admin/translations/machine` and translated in the background by the same AI service and checks as typed content (`origin` MACHINE); what an admin typed is never replaced |
| Typed content in Amharic (titles, descriptions) | `admin` `ContentTranslation*`. Fields come from the entities (`Entity.attribute`), languages and timing are settings. It needs no button: a sentence a visitor reads on a public page is queued by itself and the background run goes on until nothing waits (`drain`); a switched-on field also translates single words and everything it holds ahead of time. `ContentTranslationEntityListener` queues on save, `ContentLocalizationAdvice` replaces on a read carrying `X-Content-Language`. Never for the portals, an account's own data or private writing. Names of companies, buildings and brands are written in the language's own letters. A translation that changes a placeholder (`{{name}}`, `${x}`, `{1}`), an email address or a link is refused; an admin asks again with `/{id}/retry` or `/retry` |
| Asking an AI service | The support chat's settings (`app.support-chat.*`, any OpenAI-compatible API). `LlmMachineTranslator` shows the call; translation may have its own address, key and models (`app.content-translation.*`): several models in order, the next asked when one is used up for the day or overloaded (a free Gemini key allows 20 requests a day on some models) |
| The chat agent (Selam) on the website and in the app | `publicsupport` (`api`, `service`, `service.impl`, `rag`): `POST /api/v1/public/support/chat`, public, with optional `locale` (the reader's screen language) and `channel` (`app` for the mobile app, whose menus differ). The persona is `SYSTEM_PROMPT` in `PublicSupportChatServiceImpl` with one set of directions per channel. What it knows is added by `SupportChatRagContextService` and `SupportChatPublicKnowledge`: properties, companies, buildings, products and services, open tenders, sponsorship packages, the Expo's dates (from `ExpoDatesService`, never written in the prompt), the verification levels and the public addresses. Every read goes through the service behind a public page, so it never sees an account's data; a new kind of knowledge is a new section there, not a sentence in the prompt |
| A private question to a company | `enquiry` (`ListingEnquiry`): `/enquiries`, `/enquiries/received`, `/enquiries/mine`; the sender's account is kept when signed in |
| A chat between a buyer and an agent | `property` `PropertyConversation`: `/property-conversations`. Not the same as an enquiry |
| A public rating | `property` `Review` for a property or a company; the reviewer is always the signed-in account. `/reviews/mine` is the company's own list |
| A tender and who is invited to it | `market` `Tender*`. `TenderMatcherImpl.matches` decides: an approved company of a kind the tender takes, verified to its level (no listing needed); a company's own preferences can switch invitations off or name its only categories. `TenderSchedulerImpl` closes and opens by the clock and invites companies that come to fit an open tender. A sample tender (`Tender.sample`, set by `MarketSampleDataServiceImpl`) never sends an email: `MarketNotifierImpl` |
| The Expo's dates | `shared` `ExpoDatesService` / `ExpoDates`: a setting a super admin edits (`PUT /admin/display-settings/expo-dates`), served with `/public/display-settings` as `expo`. Never write the date in a text: use a placeholder from `ExpoDates.placeholders()` (`{{expo_dates}}`, `{{expo_ethiopian_dates_am}}`...). Branded mails, outreach mails and SEO texts are filled where they are sent; the visitor reminders follow the dates |
| Time | `shared.util.PlatformTime`, `shared.config.TimeJsonConfig`. Every stored `LocalDateTime` is UTC and leaves marked so (`...Z`); the website and the app show it in the reader's device time (the owner, 2026-12-22). A time arriving with a zone is turned to UTC, one with none is UTC. Text the server writes itself (email, PDF, SMS) is Addis Ababa time: `PlatformTime.inAddis(...)`, and says so when it gives an hour. Today is `PlatformTime.today()`, never `LocalDate.now()` |
| What failed on a phone (the app's debugging) | `admin` `AppDebug*`, `AppFailure`: an admin switches it under Settings (`PUT /admin/app-debug`), `/public/display-settings` tells the app (`appDebug`), a testing build of the app posts batches to `POST /public/app-failures`, the admin reads `/admin/app-debug/failures`. Off, nothing a phone sends is kept; rows older than `app.debug.keep-days` are removed. It holds addresses and answers, never what was typed or sent. Production builds of the app do not have it (the owner, 2026-12-23) |
| The sponsors on the opening screen (splash) | `GET /sponsorships/splash-organizations` (`SponsorshipService.getSplashOrganizations`): Exclusive and Platinum (Premium) only, the highest level first (the owner, 2026-12-23). The website and the app read it and do not choose levels themselves |
| Telling the admins something needs them | Publish `shared.dto.AdminAlert.about(record, title, message, "/admin/<page>")` with `ApplicationEventPublisher` from the service that saved the record. `notification` `AdminAlertListenerImpl` writes one `Notification` (`ADMIN_ALERT`, with the actor and the record) for every active ADMIN and SUPER_ADMIN after the commit, in the background, once per record; a failure is logged and never undoes what the person did. Never look up the admins or save a notification for them in a feature. Published today: a company registers, an enquiry, a property document upload, a content report, an Expo interest. Seeds and bulk linking do not publish |
| Verifying a property | `property` `PropertyVerification*` (`docs/PROPERTY_VERIFICATION.md`): a case links the listing's existing `PropertyDocument`s with their fingerprints and moves Draft > Pending > In review > Needs info > Verified / Rejected / Expired / Revoked, each step in an audit log. It is the only place a property becomes VERIFIED. Any admin verifies on the checklist; only a super admin overrides or revokes (the owner, 2026-12-25). A new source to check against (a land registry, a partner) is a `PropertyVerificationProvider` bean. Fayda is for individual sellers and stays optional until SMS works; it is integrated last (https://partner.fayda.et/docs) |
| A company's registration by its TIN (eTrade) | `admin` `Etrade*` (`docs/ETRADE_INTEGRATION.md`): `EtradeBusinessService`; an admin's checks at `/api/v1/admin/etrade/**` (`AdminEtradeController`), a company's own lookup at `/api/v1/etrade/businesses/{tin}`. It calls the standalone `business-etrade-validation` service (container `ethiobuildconnect-etrade-service`, the `etrade` profile in production); when that is not there a check answers 502. Developers are checked by TIN here, not by Fayda |
| A company changing its own details | `PUT /organizations/{id}` takes every attribute from the company itself, its registration number included (not another company's); only the account that owns it stays with the admins. `identity` `OrganizationDetailsReview`: when a company (not an admin) changes its name, kind, a registration number or a registration document (`uploadOrganizationDocument`), that document's review returns to PENDING, the change is kept with what was there before (`OrganizationDetailsChange`, never changed) and the admins are told (`AdminAlert`, `/admin/organizations`). A new reviewed attribute is added to `reviewed(...)` there, nowhere else (the owner, 2026-12-25) |
| A company's TIN and changing it | `identity` `OrganizationTinChange*`: `/api/v1/organizations/{id}/tin` (where it stands; `PUT` writes a TIN nobody relies on yet), `/tin-changes` (ask, withdraw), `/etrade-documents`; the admins' queue at `/api/v1/admin/organization-tin-changes` (`admin.api.AdminOrganizationTinChangeController`). A TIN is relied on (`locked`) once the company is approved, shows a verification level, or its TIN document was approved: then nobody but an admin types over it (`updateOrganization` refuses), a change is a request that keeps the active TIN, asks eTrade and stores what it said (down or unknown: the request is still made, marked so), and tells the admins. Only approval puts the new TIN in force (`OrganizationService.applyApprovedTin`): the old TIN's certificate is set aside and the TIN document goes back to review, so the verification level falls until the new certificate is in. Every step is a row that is never deleted (who asked, who decided, when, why). eTrade is a help to fill in and check, never proof of ownership or of taxes paid. `EtradeRecordPdf` writes the eTrade record as the registration and licence documents a company lacks (waiting for review, never over an upload); the TIN and VAT certificates are the tax authority's and are not on eTrade (the owner, 2026-12-25) |
| An owner's identity (Fayda) | Not built. It is a module of this backend, not its own repository (the owner, 2026-12-25); `docs/FAYDA_INTEGRATION.md` has the structure and the plan: in this repository (`identity`, behind `IdentityVerificationProvider`), its own service only when a second product needs it |
| Reporting content | `moderation` `ContentReport`: `/reports`, `/admin/reports` |
| The signed-in user and their company | `UserContext`, `OrganizationService.getCurrentUserOrganization()` |
| Choosing a workspace role after a social sign-in (onboarding) | `AuthenticationService.chooseWorkspaceRole` (`POST /api/v1/auth/choose-role`, AUTHENTICATED): Google/Apple/quick signups open a BUYER account (`createGoogleUser`/`createAppleUser`/`quickRegister`), so the website and app let a brand-new user pick a non-privileged role (BUYER/REALTOR/BANKER/SUPPLIER). It reuses `register()`'s rules (`resolveOrganizationForSelfRegistration` to join an existing approved org of the matching type) and reissues tokens. Joining an existing company (an `organizationId` was chosen) links the user for reading and raises a **pending join request** (see below): no active membership until the company admin approves (the owner, 2026-12-30). Creating a new company (`POST /organizations`, no `organizationId`) is still immediate read-write. It is onboarding only: the role is refused once the account already holds a non-buyer role or belongs to a company (then only an admin changes it) |
| Joining an existing company, and a company admin approving it | `identity` `OrganizationJoinRequest*`: when a user joins an existing approved company (via choose-role/register with an `organizationId`), `OrganizationJoinRequestService.raise` links them for reading and creates a PENDING request; `PendingMembershipFilter` (`shared.security`, after `ScopeAuthorizationFilter`) keeps a user with a pending request **read-only** — every mutating request is 403 except `/auth/**`, `/join-requests/**` and the user's own account `/users/me/**` (profile, password, deleting it): they see the company's details but cannot edit them (the owner, 2026-12-30). The company's own admin (a real-estate super agent or the `Organization.primaryContact`) decides at `/api/v1/organizations/{organizationId}/join-requests` (`OrganizationJoinRequestController`, AUTHENTICATED — a company-admin action on its own company, so NOT under `/admin`): approve activates membership (an ACTIVE non-super `RealEstateAgent` for a real-estate company; the link already exists for banks/suppliers), decline or withdraw unlinks and gives the account back the BUYER role, so the user can choose a role or another company again (the owner, 2026-12-30). A company with no admin account: `raise` publishes an `AdminAlert` instead and a platform admin decides through the same endpoints, from `GET /api/v1/admin/join-requests` (`admin.api.AdminJoinRequestController`, every pending request). Declined requests are reviewed by a super admin at `GET /api/v1/admin/join-requests/declined` (SUPER_ADMIN_SECURED; the owner, 2026-12-30). The applicant sees/withdraws their own at `/api/v1/join-requests/mine` + `/{id}/withdraw` (`MyJoinRequestController`). The admins are told by a targeted `Notification` (type `COMPANY_JOIN_REQUEST`, action `/workspace/company/members`): `identity` publishes `CompanyJoinRequestEvents.Raised` with the resolved admin user ids, `notification` `CompanyJoinRequestListenerImpl` writes one per admin after commit, like `AdminAlertListenerImpl`. All company roles (realtor/banker/supplier) go through this (the owner, 2026-12-30) |
| A link mailed to set or reset a password | `identity` `PasswordResetToken`: the table holds `PasswordResetToken.fingerprint(token)` (SHA-256), never the token; every place that saves one stores the fingerprint and `resetPassword` looks it up by it. An account that signs in with the seeded sponsors' starting password (`app.seed.default-password`) is held to the password change (the owner, 2027-01-01): `identity.service.StartingPassword` says which password that is, `login` sets `User.mustChangePassword`, and `shared.security.PasswordChangeRequiredFilter` refuses every request of that account (403, `code` `PASSWORD_CHANGE_REQUIRED`) except `/auth/**`, `GET /users/me` and `POST /users/me/password`, until it has chosen its own; the starting password cannot be chosen again. The sign-in answer carries `passwordChangeRequired` |
| A construction project's team, tasks, milestones, issues and documents | `construction` `ProjectTeam*`, `ProjectTask*`, `ProjectMilestone*`, `ProjectIssue*`, `ProjectDocument*` (tables from V17), all under `/api/v1/construction-projects/{id}`: `/team` (people of the project's own company only; `/candidates`; removing someone unassigns their unfinished tasks), `/tasks` (each in a phase; one level of sub-tasks, `parentTaskId`; given only to an active team member; a phase with tasks takes its % and status from them, cancelled ones left out, and stays below 100% while one is unfinished; reopening a completed task takes away its 100%), `/milestones`, `/issues` (reported by the caller; dated when resolved or closed), `/documents` (multipart; kept under `uploads/private/project-documents/`, read only through `/documents/{id}/file`; a file with an earlier one's name is its next version). `overdue` is decided here with `PlatformTime.today()`. `/choices` gives every status, type and role from the enums, so no screen lists them. `GET /api/v1/construction-tasks/mine` is the caller's own tasks in every project. `/daily-logs` is the site diary (V135; one entry a day, none for a day to come, written by the caller). `/change-orders` (V135) are variations: numbered per project, proposed, then approved or rejected by someone other than who asked (`/decision`; an admin may), withdrawn only while proposed (`/cancel`), never deleted; approved ones revise the budget and the end date in `/budget` without changing the project's own budget or planned end date. `/budget` is planned against spent (the phases' actual costs) and committed (material orders not draft, cancelled or returned), per phase too. Giving someone a task or an issue writes them a `CONSTRUCTION_ASSIGNED` notification (`ConstructionAssignmentEvent`, `notification` `ConstructionAssignmentListenerImpl`, after the commit). Access follows the project (`ConstructionAccessGuard`) |
| A bill of quantities (BoQ) and its cost | `construction` `BillOfQuantities`, `BoQItem`, `BoqRateComponent` (V136), `/api/v1/bills-of-quantities`: lines in sections with item numbers (a blank number is given by the server: `2.03` is the third line of the second section), a kind (measured, or an amount set aside: provisional sum, prime cost, daywork), a phase of the project, wastage %, and optionally the parts one unit costs (material, labour, equipment, subcontract: quantity per unit times rate), which then set the unit price. Overhead, profit and contingency % are added on the lines' total. Every figure is `BoqCosts`, returned as `summary` (by kind, section, phase and part), so no screen adds it up; marketplace prices are VAT inclusive, so no VAT is added on top. `POST /{id}/approve`: someone other than who prepared it as it stands (`preparedBy`; an admin may; `canApprove` says so); an approved bill is neither changed nor deleted, and the approved bills set the budget of every phase their lines name. Ordering from it is `POST /api/v1/market/orders/from-boq`. The plan for creating a BoQ and a work plan from a site design is `docs/CONSTRUCTION_DESIGN_TO_BOQ.md` |
| Who may call an endpoint | `@AuthPolicyScope` on the controller or method |
| What kind of file an upload is | `file.getContentType()`, as before. `media.api.UploadTypeFilter` gives a file that names no kind (`application/octet-stream`, as the app sent every file) the kind its name's ending stands for, once for every upload; a file that names its kind is left as it is. Do not read the name's ending in a service |
| Stored files | `MediaStorageService` (see below) |
| Money | The ledger (see below) |
| A list a portal shows as a table | `shared.repository.TableQuery`, do not write a search or a filter per list. It reads the entity's own fields: `where(Entity.class, params)` is the search (`q`) and a filter for every field sent as its own parameter (text contains, a choice, yes/no, a range `from..to` for numbers and dates, dates as whole UTC days); `page(Entity.class, params, usualSort)` is `page`, `size`, `sort=field,asc` with an unknown field ignored; `describe(page, Entity.class)` returns the Spring `Page` with `tableFields`, which tells the website's one table (`shared/components/DataTable.vue`) what it can filter and sort by. A new field needs no change. Fields that hold secrets are never offered. A list that can grow past a few hundred rows must be paged, sorted and filtered here, not in the browser. The ledger keeps its own search (`q`) and order |
| Public addresses and slugs | `shared.seo.PublicPaths`, `OrganizationSlugListener` |
| Something a public page reads with no sign-in | Its own controller under `/api/v1/public` (`Public*Controller`). Never open a signed-in address |

Add a row when you add something another task could rebuild.

## Checks that are easy to get wrong

- Unit tests only: `mvn test`. Integration tests are named `*IT` and run only when named:
  `mvn test -Dtest='*IT,*Test' -Dsurefire.failIfNoSpecifiedTests=false`. Run all of them when a
  change touches every request or every save (an advice, a filter, an entity listener).
- After moving or renaming a migration or a class, `mvn clean` first: stale files in `target` cause
  "more than one migration with version N".
- A Postgres built from the migrations: create an empty database with the `vector` extension, then
  run the test with `-Dspring.datasource.url=jdbc:postgresql://localhost:5432/<db>`,
  `-Dspring.flyway.enabled=true`, `-Dspring.jpa.hibernate.ddl-auto=none` and the PostgreSQL dialect.
  Tests that assume an empty database (`MarketSampleDataIT`, one case of `ConfirmedSponsorSeedIT`)
  fail there and are not a regression.
- The next migration number is one above the highest in `db/migration` **on `main` and on the
  branch**. Never edit a migration that is on `main`.
- A test that saves in a new transaction needs `@Transactional(propagation = NOT_SUPPORTED)` and its
  own clean-up, or `BaseIntegrationTest`'s transaction hides the rows.
- The company's registered name is **Dream Team Trading PLC**.

## Things that have gone wrong before

- **Tests run on H2 with `ddl-auto`, production runs the Flyway schema.** They differ: production has
  constraints and legacy columns the entities do not show (for example `properties.price` NOT NULL,
  `chk_properties_price`, the `unique_org_sponsorship_live` index). A change that writes data must also
  be run against a Postgres built from the migrations before it is called done.
- **An address that asks for sign-in is never opened for the public site** (the owner, 2026-12-22).
  What a public page needs gets its own address under `/api/v1/public` (`PublicOrganizationController`
  for a company by the name in its address) and the signed-in one stays as it was. A handler marked
  `UNSECURED` can still be closed by a URL rule in `OAuth2ResourceServerConfig`, which runs first:
  `/organizations/**` closed `/organizations/by-slug/{slug}` and visitors were told to sign in on
  every company page. Mark a handler `UNSECURED` only when it is public; `PublicEndpointsOpenIT` asks
  every such GET as a visitor. A bank's loan products and a profile picture's file are public reads
  (the owner's decision) and are opened in both places.
- **An address under `/api/v1/auth` is public only when its handler says `UNSECURED`.**
  `shared.security.PublicAuthEndpoints` reads that from the handlers; those addresses are served by
  the public chain (no token is read, so sign-in answers a caller with an expired token) and every
  other one goes through the main chain and `ScopeAuthorizationFilter` like the rest of the API.
  Before (2026-12-30), both skipped all of `/api/v1/auth/**`: `POST /auth/choose-role` failed for
  every user with "User ID not found in security context" while its service test passed, and a new
  endpoint there was open whatever it declared. There is no list to add to; test such an endpoint
  over HTTP (`ChooseRoleEndpointIT`), not only its service.
- **No payment key is written in `application.yml`** (the owner, 2027-01-01). The repository is
  public; Chapa's sandbox key and webhook secret were its fallbacks, and the compose file did not
  pass `CHAPA_*`, so production could run on a webhook secret anyone could read. With no secret key
  Chapa is not offered; with no webhook secret every notice is refused.
- **A GitHub secret reaches the app only if `deploy/docker-compose.prod.yml` passes it.** The deploy
  exports secrets on the droplet; the app container gets `deploy/.env` plus the names listed under
  `environment:`. A new setting that comes from a secret needs a line there (a name with no value).
- **The frontend's nginx serves `/api/v1/uploads/` from disk.** Files the application stores belong
  there, through `MediaStorageService`, at `/api/v1/uploads/{organizations|listings|properties}/{id}/{uuid}.ext`.
- **A public read moved under `/api/v1/public/**` must still be localized.** `ContentLocalizationAdvice`
  skips a path when any segment is private, and `public` is NOT one of them: the public mirror of a
  read (a company by slug, market statistics) is localized exactly like the signed-in read. Only the
  UI-strings endpoint is excluded, by its own `translations` segment. When moving a public read under
  `/public`, do not add `public` to the advice's `PRIVATE` list, or the directory and company pages
  go back to English (`ContentLocalizationAdviceTest`).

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
- When the owner states a rule or corrects a decision, write it in this file in the same change.
- Run `mvn spotless:apply` and the affected tests before pushing.
- Do not open a pull request unless asked, and never merge one: the owner merges.
- Do not send email to a partner or a bank from a test, a seed or a script.
- Releases: see `docs/RELEASING.md`.
