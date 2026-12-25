# Fayda (national ID): where the integration should live

Status: **not built**. **Decided (the owner, 2026-12-25): Fayda is one module inside this backend,** not its own repository or a library. What follows is the reasoning and the plan. Fayda
stays optional for sellers until SMS works, and is integrated last (the owner).

## What is known, and what is not

From https://partner.fayda.et/docs (the index page, read 2026-12-25):

- The integration is **eSignet OIDC**: an authorization request, a redirect back to a registered
  redirect URI, then a token exchange.
- The partner authenticates the token exchange with a **signed client assertion** (RS256,
  `client_assertion_type=urn:ietf:params:oauth:client-assertion-type:jwt-bearer`), using a client
  id and an RSA private key (a JWK) issued when the partner registers.
- There is a sandbox with test FAN numbers and a fixed test OTP, so the ID holder confirms with an
  OTP on Fayda's own pages.

Not read yet (they are on Fayda's Confluence and GitHub, linked from that page): which claims come
back, the production onboarding steps, and any rule on storing the ID number. **These decide the
data model and must be read before phase 1.**

## The three options

| | Own repository and service (as eTrade) | Shared library | A module in the backend |
|---|---|---|---|
| Who else would use it | No one today | No one today | — |
| Where the person's session is | In the backend; the service would need it passed across (state, nonce, who is signing in) | In the backend | In the backend |
| The private key | A second place that holds a secret | In whoever uses the library | One place, with the other secrets |
| Deployment | Another container on a 2 GB droplet, another pipeline, another thing that can be down | None | None |
| Redirect URI | Must still be on our domain, so the backend or Caddy fronts it anyway | Ours | Ours |
| Cost of being wrong | High: two repositories to change for every finding in the sandbox | Medium: a release for every change | Low: one change, one deploy |

### Why eTrade is its own service and Fayda should not start as one

eTrade earned a service of its own: it wraps a government page that needs a TLS fix, a Referer, a
cache and its own failure handling, it knows nothing about our users, and any product could ask it
"what is registered under this TIN?". It is a stateless lookup.

Fayda is the opposite shape. It is a **sign-in redirect that belongs to one person's session**: we
create the `state` and `nonce`, the person leaves for Fayda and returns to our address, and the
answer is attached to our user and our verification case. Almost all of the work is on our side of
the boundary. A separate service would hold the key and make one HTTP call, and we would still write
the session handling, the callback and the storage here.

## Recommendation

**Build it as a module inside this repository first, behind an interface. Do not create a
repository or a library now.** Extract it into its own service only when one of these is true:

1. a second product (not this backend) needs Fayda;
2. Fayda's production onboarding requires something the backend cannot give (a fixed outbound IP,
   a network or audit boundary for the key);
3. the key must be kept away from the application for compliance.

The interface is what makes that extraction cheap later: the callers never change.

## Structure

In the existing `identity` package (no new top-level package):

```
identity
├── service/IdentityVerificationProvider      port: start(user, purpose) -> redirect URL;
│                                             complete(state, code) -> VerifiedIdentity
├── service/impl/FaydaOidcProvider            eSignet: authorization URL, client assertion, token
│                                             exchange, userinfo; the only class that knows Fayda
├── service/impl/NoIdentityProvider           the default while Fayda is off: says "not available"
├── service/IdentityVerificationService       stores the outcome, publishes an event
├── domain/IdentityVerification               user, provider, status, verified_at, expires_at,
│                                             the claims we are allowed to keep
└── api/IdentityVerificationController        POST /api/v1/identity-verifications (start)
                                              GET  /api/v1/identity-verifications/callback
                                              GET  /api/v1/identity-verifications/mine
    api (admin module) AdminIdentityVerificationController   /api/v1/admin/identity-verifications
```

- Settings: `app.fayda.enabled` (off by default), `client-id`, `issuer`, `redirect-uri`,
  `private-key-jwk` (a secret: a GitHub secret passed in `deploy/docker-compose.prod.yml`, never in
  the repository). Off, the website shows no Fayda button and nothing else changes.
- Property verification does not learn about Fayda. A `PropertyVerificationProvider` bean reads
  "has this owner a current identity verification?" and ticks the owner's identity on the case.
- Keep as little as the rules allow: by default a reference and the verified name, not the photo,
  and the ID number masked. Decide after reading Fayda's storage rules.
- The website gets one button ("Confirm with Fayda") in the seller's verification panel; the app
  opens the same address in the browser.

## Plan

| Phase | What | Done when |
|---|---|---|
| 0 | Register as a partner; read the claims, onboarding and storage pages; write what may be stored into this file | The open questions above are answered |
| 1 | The interface, the entity and migration, `NoIdentityProvider`, the admin list; Fayda off | Tests pass; nothing visible changes |
| 2 | `FaydaOidcProvider` against the sandbox (test FANs, the test OTP), with a mock server in tests | A sandbox identity completes end to end on a test deployment |
| 3 | The button in the seller's panel and the app; the provider bean for property verification | A case shows "owner's identity confirmed by Fayda" |
| 4 | Production credentials, switched on by the setting; still optional for sellers | The owner switches it on |
| 5 | Only if a trigger above is met: move `FaydaOidcProvider` behind HTTP into its own repository, as eTrade is. The interface, the entity and the endpoints stay here | — |
