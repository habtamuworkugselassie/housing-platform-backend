# Property verification

A property is verified through a **verification case**. The badge it gives is the platform's own
check of the papers; it is not a legal guarantee of title, and the public page says so.

## What exists and what does not

| Source | Today |
|---|---|
| The platform's reviewers (manual) | Built. Every case is decided by a person. |
| A company's registration, by TIN (eTrade) | Built (`etrade`, `docs/ETRADE_INTEGRATION.md`): the reviewer sees whether the developer's name, licence and registration match the Ministry of Trade's record. It needs the `business-etrade-validation` service to be running. |
| An individual owner's identity (Fayda) | **Not connected.** Every listing belongs to a company; a property the company lists for its owner (`listedByRepresentative`) is a person's, and that is where Fayda applies (`sellerKind` INDIVIDUAL). A company's own property is checked by the company's TIN on eTrade. The seller may type a Fayda number; it is optional until SMS works (the owner, 2026-12-25). The integration follows https://partner.fayda.et/docs and is done last. |
| Land registries (Addis cadastre, e-Land), licensed partners | Not connected: they need an agreement. A new source is a `PropertyVerificationProvider` bean. |

## The case

`property_verifications` (one row per attempt; the newest is the current one), with
`property_verification_documents` (the listing's existing `property_documents` it was sent with,
each with the file's fingerprint at that moment) and `property_verification_audit_logs` (every
change of state; never updated or deleted).

```
DRAFT -> PENDING -> IN_REVIEW -> VERIFIED -> EXPIRED
            |  ^         |           |-----> REVOKED
            v  |         v           '-----> PENDING   (the listing was edited)
         NEEDS_INFO   REJECTED
```

- **The seller** (`/api/v1/properties/{id}/verification`): writes the parcel number, sub-city,
  woreda, house number, unit, title deed reference and the owner's name, and whether they list for
  the owner. Sending needs the parcel, the owner, the sub-city and a title document (title deed,
  land lease or master title); a representative also needs the power of attorney. A closed case is
  not reopened: changing the details starts a new one.
- **Any admin** (`/api/v1/admin/property-verifications`): takes it into review, asks for more
  information, rejects with a reason, or verifies **on the checklist** (owner matches, parcel
  matches, mortgages/liens/court orders checked, power of attorney valid when there is one).
  Verifying the case verifies the documents it rests on.
- **A super admin only**: verifies without the checklist (`/override`, the reason is mandatory and
  is kept) and withdraws a verification (`/revoke`).
- Verified cases hold for `app.property-verification.valid-months` (12) unless the reviewer names
  another time, then become EXPIRED by themselves.

`PropertyVerificationServiceImpl.reflectOnProperty` is the one place a property's
`verificationStatus` becomes VERIFIED (buying needs it), with `verifiedAt` and
`verificationExpiresAt` for the public page.

## Checks against fraud

- **The same parcel twice.** The parcel number is kept in one spelling (`parcel_key`); a second
  listing stating the same jurisdiction, parcel and unit is flagged on the case and in the admins'
  notification. It is flagged, not blocked: the reviewer decides.
- **A file changed after sending.** Each document's fingerprint is kept with the case and the
  stored file is hashed again when the reviewer opens or verifies it; a different file stops the
  verification.
- **A listing changed after verification.** Changing its address, city, unit, building or seller
  sends a verified case back to PENDING and takes the badge off until it is verified again.
- **Identity papers stay with the reviewers.** An owner's ID, a power of attorney and its
  grantor's ID are never listed to buyers nor quoted in an agreement
  (`DocumentType.shownToBuyers`).

## Not built

Encumbrances as their own records, the master title linked to its units, reading a deed's text or
QR code by machine, encrypting the reviewers' notes with a key service, retention rules, and the
separate reviewer / verification admin / auditor roles (the owner chose the existing roles).
