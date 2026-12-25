# eTrade integration (business details by TIN)

The Ministry of Trade's eTrade portal publishes a business licence checker at
`https://etrade.gov.et/business-license-checker?tin=<TIN>`. The platform shows, and compares
against, the official registration of an organization from its Tax Identification Number (TIN).

```
browser ──JWT──▶ backend (/api/v1/admin/etrade/**, /api/v1/etrade/**) ──X-API-Key──▶ business-etrade-validation ──Referer──▶ etrade.gov.et
                 auth, organization comparison            (own repository)
                                                          cache, TLS fix, mapping
```

The **standalone service** lives in its own repository, [https://github.com/habtamuworkugselassie/business-etrade-validation](https://github.com/habtamuworkugselassie/business-etrade-validation), and is the only thing
that talks to etrade.gov.et. The backend keeps the user-facing endpoints, authorization and the
comparison with our organization records, and calls the service over HTTP.

## Our API

The code is in the `admin` module. What an admin checks is under `/api/v1/admin/etrade`
(`AdminEtradeController`, `ADMIN_SECURED`); a company reading its own registration for its own
form uses the one signed-in address (`EtradeController`, `AUTHENTICATED`).

| Method | Path | Who | Purpose |
| --- | --- | --- | --- |
| `GET` | `/api/v1/admin/etrade/organizations/{organizationId}/verification` | Admin | Looks up the organization's stored TIN and reports whether its name, licence number and business registration number match eTrade, and whether a licence is valid today. Nothing is stored. |
| `GET` | `/api/v1/admin/etrade/businesses/{tin}` | Admin | Any TIN: registration and every licence under it. `?includePhotos=true` adds managers' photos as `data:image/jpeg;base64,…` (hundreds of KB each). |
| `GET` | `/api/v1/etrade/businesses/{tin}` | Signed in | The same lookup, for the company's own form ("Use these details"). |

Status codes: `400` malformed TIN (must be 10 digits; spaces, dashes, dots and slashes are
stripped) or integration disabled; `404` eTrade has no record; `403` not allowed to check that
organization; `502` eTrade unreachable or answered with something unexpected.

Example (`/api/v1/admin/etrade/businesses/0081723672`):

```json
{
  "tin": "0081723672",
  "businessName": "FIREW WONDE BELAY",
  "businessNameAmharic": "ፍሬው ወንዴ በላይ",
  "legalCondition": { "code": "1", "name": "Sole Proprietorship", "nameAmharic": "ግለሰብ ነጋዴ" },
  "registrationNumber": "AA/LK/14/1/3631426/2016",
  "registrationDate": "2022-12-01",
  "paidUpCapital": 500.0,
  "associates": [{ "name": "FIREW WONDE", "nameAmharic": "ፍሬው ወንዴ" }],
  "businesses": [
    {
      "id": "1e18bf2a-6532-4249-b937-65ffbeb4cb54",
      "tradeName": "FIREW WONDE BELAY",
      "tradeNameAmharic": "ፍሬው ወንዴ በላይ",
      "licenseNumber": "YK/AA/14/672/5990336/2016",
      "dateRegistered": "2024-08-30",
      "renewalDate": "2026-09-02",
      "renewedFrom": "2026-07-08",
      "renewedTo": "2027-07-07",
      "licenseStatus": "ACTIVE",
      "sectors": [{ "code": 62222, "description": "Retail trade in beverage products" }]
    }
  ],
  "hasActiveLicense": true,
  "fetchedAt": "2026-10-04T11:05:40Z",
  "sourceUrl": "https://etrade.gov.et/business-license-checker?tin=0081723672"
}
```

`licenseStatus` is derived from `renewedFrom`/`renewedTo` against today's date: `ACTIVE`,
`EXPIRED`, `NOT_YET_VALID`, or `UNKNOWN` when eTrade gives no parseable dates (it sometimes returns
the literal text `Data not available`; that text is kept in the matching `*Raw` field).

## A company's TIN and changing it

eTrade fills in and checks; it is not proof of who owns a company or that its taxes are paid, and
nothing here treats it as one. Code: `identity` `OrganizationTinChange*`, migration `V129`.

| Address | Who | What |
|---|---|---|
| `GET /api/v1/organizations/{id}/tin` | the company, an admin | the TIN in force, `locked`, the waiting request, all its requests |
| `PUT /api/v1/organizations/{id}/tin` | the company, an admin | writes a TIN nobody relies on yet (ten digits, not another company's) |
| `POST /api/v1/organizations/{id}/tin-changes` | the company | asks for a change (`tin`, `reason`) |
| `POST /api/v1/organizations/{id}/tin-changes/{changeId}/cancel` | the company | withdraws a waiting request |
| `POST /api/v1/organizations/{id}/etrade-documents` | the company, an admin | the eTrade record as the documents the company lacks |
| `GET /api/v1/admin/organization-tin-changes` (`/count`, `/{id}`) | admins | the queue (`TableQuery`), how many wait, one request with eTrade's record |
| `POST /api/v1/admin/organization-tin-changes/{id}/recheck`, `/approve`, `/reject` | admins | ask eTrade again; decide |

- **Locked.** A TIN is relied on once the company is approved, shows a verification level, or its TIN
  document was approved. From then on `PUT /organizations/{id}` refuses a different TIN from anyone
  but an admin, and the company asks for a change.
- **A request never touches the active TIN.** It records the TIN in force, the new one, the reason
  and who asked; asks eTrade for the new TIN and keeps the whole answer (`etrade_snapshot`) with
  whether the name matches and a licence is active; notes whether another company holds the TIN;
  and tells the admins (`AdminAlert`, `/admin/organization-tin-changes`). One request waits at a time.
- **eTrade down, slow or without the TIN** does not stop the request: it is saved as `UNAVAILABLE`
  or `NOT_FOUND` and the admin decides on the company's documents, or asks again with `recheck`.
- **Approval** puts the new TIN in force, sets the old TIN's certificate aside (its address stays on
  the request) and returns the TIN document to review, so the company's verification level falls
  until the certificate of the new TIN is uploaded and checked. A TIN another company holds is
  refused. **Refusal** needs a reason, which the company reads, and changes nothing. Either way
  the account that asked gets a notification.
- **The trail** is the table itself: rows are never deleted or reused, and each holds who asked,
  who decided, when and why.
- **Documents from eTrade.** eTrade gives data, not certificate files. `EtradeRecordPdf` writes the
  record as a PDF (it says on the page that it is not a certificate) and stores it as the business
  registration and, when eTrade lists licences, the licence document, only where the company has
  none and waiting for an admin's review. Refused when eTrade holds the TIN under another name.
  The TIN certificate and the VAT certificate come from the tax authority and are uploaded.
- **Not there:** a lookup by licence number and a registered address. The eTrade service answers
  by TIN only and its record has no address; both need a change in `business-etrade-validation`.

## Upstream API (as observed, October 2026) — implemented in business-etrade-validation

`GET https://etrade.gov.et/api/Registration/GetRegistrationInfoByTin/{tin}/{lang}`

* No authentication, but the request **must carry a `Referer` of an etrade.gov.et page**, otherwise
  the server answers `417 Invalid referer headerr`. We send
  `https://etrade.gov.et/business-license-checker`.
* `lang` is `en` or `am`. Only `en` returns Gregorian dates (`M/d/yyyy`); `am` returns the same
  record with Ethiopian-calendar dates, which we do not convert, so we always query `en`.
* `200` + JSON when the TIN is registered; `204` with an empty body when it is not (also for
  malformed TINs). Several all-zero style TINs (`0000000000`, `0000000123`) are real placeholder
  records upstream, so "looks fake" is not "not found".
* Response fields are PascalCase and keep upstream typos (`LegalCondtion`, `LicenceNumber`). The
  raw shape lives in `EtradeRegistrationResponse`; everything else sees `EtradeBusinessDetails`.
* Legal-form codes come from `GET /api/LegalStatus/{lang}`; the table is embedded in
  `EtradeLegalCondition` so we do not make a second call.
* The server is slow (2–20 s) and occasionally resets connections. The service caches successful
  lookups in Caffeine (`ETRADE_CACHE_TTL`, default 6 h); misses are not cached.

### TLS: incomplete certificate chain

etrade.gov.et sends only its leaf certificate (issued by *GlobalSign GCC R3 EV TLS CA 2025*) and
omits the intermediate, so a stock JDK fails with `unable to find valid certification path` (curl:
`unable to get local issuer certificate`). The intermediate is bundled in the service repository at
`src/main/resources/etrade/globalsign-gcc-r3-ev-tls-ca-2025.pem` (fetched from the leaf's AIA URL,
`http://secure.globalsign.com/cacert/gsgccr3evtlsca2025.crt`, valid until 2027-07-16) and added as
an extra trust anchor **for this client only**; the JVM's default trust store is unchanged and
hostname/validity checks still apply. If the server starts sending a full chain, set
`ETRADE_TRUST_BUNDLED_INTERMEDIATE=false`. If GlobalSign rotates the intermediate, replace the PEM
(the `EtradeTrustMaterialTest` asserts its subject and validity).

## Configuration

Backend (where the service is):

```yaml
etrade:
  enabled: ${ETRADE_ENABLED:true}
  service-url: ${ETRADE_SERVICE_URL:http://localhost:8085}
  service-api-key: ${ETRADE_SERVICE_API_KEY:}     # one of the service's ETRADE_SERVICE_API_KEYS
  connect-timeout: ${ETRADE_CONNECT_TIMEOUT:5s}
  read-timeout: ${ETRADE_READ_TIMEOUT:40s}
```

Service (upstream, cache, keys): see the README in https://github.com/habtamuworkugselassie/business-etrade-validation. `docker compose up etrade-service`
pulls its image (`ghcr.io/habtamuworkugselassie/business-etrade-validation:latest`) and runs it on 8085, which is the backend's default.

The container is named `ethiobuildconnect-etrade-service` in both compose files. In production
(`deploy/docker-compose.prod.yml`) it is behind the `etrade` profile, on the stack's internal
network only: no published port and no Caddy route, since only the API calls it
(`ETRADE_SERVICE_URL` defaults to `http://etrade-service:8085` there). Every backend deploy pulls
the image and starts or updates the service; when the pull fails the deploy goes on with a warning
and every check answers 502. Two things are set once on GitHub: the package
`business-etrade-validation` must give the `housing-platform-backend` repository read access
(Package settings > Manage Actions access), because the deploy pulls with this repository's own
token; and the secret `ETRADE_SERVICE_API_KEY`, which the API sends and the service accepts
(without it the service accepts any caller on the internal network).

## Code map

```
backend: com.housingplatform.admin
├── api/AdminEtradeController             /api/v1/admin/etrade (admins)
├── api/EtradeController                  /api/v1/etrade/businesses/{tin} (a company's own form)
├── dto/EtradeBusinessDetails             public shape (same JSON as the service)
├── dto/EtradeLegalCondition
├── dto/EtradeOrganizationVerification
├── service/EtradeBusinessService         TIN normalisation, 404/403 rules, organization comparison
├── service/EtradeProperties              service URL, API key, timeouts
├── service/EtradeServiceClient           port
├── service/EtradeUnavailableException    -> 502 (GlobalExceptionHandler)
└── service/impl/EtradeServiceRestClient  GET {service}/api/v1/businesses/{tin}; 404→empty, 400→BusinessException

business-etrade-validation (own repo): com.housingplatform.etradeservice
├── api/BusinessController           GET /api/v1/businesses/{tin}
├── config/ApiKeyFilter              X-API-Key on /api/**
├── config/CacheConfig               Caffeine
├── client/EtradeRestClient          RestClient over JDK HttpClient; Referer, 204/417 handling
├── client/EtradeTrustMaterial       SSLContext = JDK anchors + bundled intermediate
├── client/EtradeRegistrationResponse upstream wire record
├── dto/…                            EtradeBusinessDetails, EtradeLegalCondition
└── service/EtradeBusinessMapper, EtradeBusinessService (cached fetch)
```

## Tests

Backend:

* `EtradeServiceRestClientTest` – MockRestServiceServer: API key header, deserialisation, 404/400/401/502.
* `EtradeBusinessServiceTest` – TIN rules, disabled switch, organization comparison.
* `EtradeServiceLiveSmokeTest` – hits a running etrade-service; skipped unless
  `ETRADE_SERVICE_LIVE_TEST=true` (`ETRADE_SERVICE_URL`, `ETRADE_SERVICE_API_KEY`).

Service (`./mvnw verify` in https://github.com/habtamuworkugselassie/business-etrade-validation):

* `EtradeRestClientTest` – upstream parsing, Referer header, 204, 417, 5xx, HTML-200.
* `EtradeTrustMaterialTest` – the bundled CA is the right one and still valid.
* `EtradeBusinessMapperTest`, `BusinessApiTest`, `OpenAccessApiTest` – mapping, HTTP surface, auth.
* `EtradeLiveSmokeTest` – hits etrade.gov.et; skipped unless `ETRADE_LIVE_TEST=true`.

## Frontend

* `src/shared/api/etrade.ts` – typed client + `normalizeTin` + `etradeErrorMessage`.
* `src/shared/components/EtradeBusinessCard.vue` – renders a record (and match flags).
* Realtor dashboard, *Edit organization* → TIN field: **Look up on eTrade**, then **Use these
  details** fills business registration number, licence number and (if empty) the name.
* Admin → Organizations → view → *TIN registration* tab: **Check against eTrade** shows the record
  with name / licence / registration / active-licence match flags next to the document review.

## When every lookup fails with "PKIX path building failed"

etrade.gov.et sends only its own certificate, not the one that signed it, so the lookup service has
to hold that intermediate itself. When the ministry renews under a different intermediate, every
lookup fails (the service logs `certificate_unknown ... unable to find valid certification path`,
our screens say eTrade could not be reached). It happened on 2026-12-02: GlobalSign GCC **R3** EV
TLS CA 2025 became GCC **R46** EV TLS CA 2025.

The service reads the intermediates from `deploy/etrade/trusted-intermediates.pem` in this
repository (mounted into the container, `ETRADE_INTERMEDIATE_CERTIFICATE`). To fix it:

1. Find the address of the new intermediate in the ministry's certificate:
   `openssl s_client -connect etrade.gov.et:443 -servername etrade.gov.et </dev/null | openssl x509 -noout -text | grep "CA Issuers"`
2. Download it, turn it to PEM (`openssl x509 -inform DER -in x.crt -out x.pem`) and check that it
   chains to a root the system trusts: `openssl verify x.pem`.
3. Add it to the end of `trusted-intermediates.pem` (certificates only, no other text), merge, and
   the next backend deploy restarts the service with it.

Trusting an intermediate this way does not weaken the check: the ministry's certificate must still
be signed by exactly that authority, carry the right name and be in date.

## What eTrade answers, and what it does not (audited 2026-12-25 with a real TIN)

- **A licence's status is eTrade's own.** The eTrade service asks for every licence on eTrade's licence
  address and passes on its word (`etradeStatus`, `statusDescription`: "Is active", "Is active, needs to
  be renewed", "Not renewed for 2 years, needs to be closed"). A licence stays active through its renewal
  period, months after the end of the budget year it was renewed for: its dates alone would call it
  expired. Only when eTrade does not answer for a licence are the dates used, and then a licence past
  its end by less than two years is `UNKNOWN`, not `EXPIRED`.
- **Dates.** eTrade answers in Gregorian dates when asked in English and shows Ethiopian dates on its
  Amharic page. Every date carries both (`renewedTo` and `renewedToEthiopian`, day/month/year); the
  screens and the generated documents show both (the owner, 2026-12-25).
- **The address** (region, zone, woreda, kebele, house number) is on each licence; the record's own
  `address` is that of a licence in force.
- **No document.** eTrade's public checker gives data only: no certificate, no scan, no PDF. The
  portal's document addresses answer only to a signed-in eTrade account. The registration and licence
  documents we attach are written by us from the record (`EtradeRecordPdf`) and say so.

