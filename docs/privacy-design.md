# Privacy & anonymity design

Taxistes exists to let people call out abuse without exposing themselves. Every layer follows
the same rules. Items marked ✅ are implemented; ◻ are planned (phase in brackets).

## Principles

1. **No PII required, ever.** ✅ Reporting and browsing the map need no account. An account is
   a keypair generated on the device; the server never learns a name, phone or email unless the
   user opts into email recovery. ✅ (`account/`)
2. **Pseudonyms, not usernames.** ✅ Generated server-side (adjective + animal + number), unique,
   regenerable. The database stores a language-neutral key (`calm-dolphin-42`) rendered per request
   in en / fr / ar-TN with gender agreement (`account/Pseudonyms`).
3. **Device identity, not passwords.** ✅ Secure Enclave / Android Keystore / WebCrypto P-256 key;
   sign-up and login = sign a single-use server nonce (`taxistes-auth-v1:<nonce>`); 15-minute ES256
   JWT + rotating refresh token (stored as SHA-256). Re-using a rotated refresh token revokes the
   device. Every request re-checks that the device and account still exist, so revoking a device or
   erasing the account takes effect immediately. Last-use dates are kept at **day precision** only.
4. **Recovery without identity.** ✅ Default is a one-time recovery code (100 bits, stored as a
   peppered hash, replaced on every use). Optional email is verified by an e-mailed code, then
   stored as AES-256-GCM ciphertext (`TAXISTES_EMAIL_KEY`, bound to the user id) plus a peppered
   hash for lookup, in its own table, deletable alone. The recovery endpoint answers the same whether
   or not an address is known. Recovering signs every other device out.
5. **Location minimisation.** ✅ Only the single pin the user confirms is stored — never GPS
   traces. By default the pin is **snapped to a 0.001° grid (~100 m) before it is written**
   (`LocationPrecision.APPROX_100M`); the exact point is kept only when the user opts in
   (`shareExactLocation: true`) and is never served by public endpoints, which snap again on
   read. Governorate is derived server-side with PostGIS from bundled boundaries, so no external
   geocoder ever sees a coordinate.
6. **No third-party trackers.** ✅ No analytics SDKs, no Google services. ◻ (8) Map tiles will
   be self-hosted (PMTiles extract of Tunisia) so even tile requests leak nothing.
7. **IP handling.** ✅ IPs are never stored. Rate limiting keys are `HMAC(daily key, ip)`
   held in memory and wiped every UTC midnight (`ratelimit/RateLimitFilter`, which also caps `/auth/*`). ◻ (8) Nginx
   access logs anonymise the last octet.
8. **Install ids.** ✅ Clients send a random `X-Install-Id`; the server stores only
   `HMAC(pepper, id)` on the report, for abuse control and dedup. Without the server pepper a
   database dump cannot be linked to a device.
9. **Right to erasure.** ✅ `DELETE /me` deletes the account row; devices, tokens, recovery data
   and flags cascade, and the user's reports are de-linked (`reporter_user_id = NULL`) — or
   withdrawn first with `?withdrawReports=true`. Authors can also withdraw single reports
   (`DELETE /me/reports/{id}`). An hourly job purges expired challenges and dead refresh tokens
   (rotated ones are kept 30 days to detect re-use).
10. **Public output is aggregate or anonymised.** ✅ Public endpoints return coarse coordinates,
    incident type, time and governorate — never reporter identity, never free text (withheld
    until moderation exists ◻ (7)). Taxi lookups aggregate counts per vehicle; a vehicle is not
    a person.
11. **Anti-abuse without de-anonymising.** ✅ Per-IP and per-install hourly caps.
    ◻ (7) App Attest / Play Integrity on submission, Turnstile on web only once a cap is hit,
    user flags + moderator queue.
12. **Reliability without exposing who reports.** ✅ Each report gets a public level (LOW / MEDIUM /
    HIGH, view `report_reliability`) from a verified e-mail, a declared identity document and
    corroboration by other devices. The public sees only the level, never which signal raised it.
    An identity document (CIN or student card) is stored only as `HMAC(pepper, type + number)` in
    `user_identity_document`: the number is never stored, never returned and not verified; the hash
    only stops one document from backing two accounts. Declaring is rate-limited per address, since
    a 409 tells whether a number is already declared. Erasing the account deletes the row.
13. **No contact data in free text.** ✅ (Phase 8) Phone and identity card numbers (8 digits, also in
    Arabic digits, with or without +216), e-mail addresses, links and `@accounts` are replaced by a
    placeholder (`[numéro]`, `[lien]`…) **before** a description or a flag comment is stored
    (`privacy/PersonalData`); the app tells its user. Texts saved earlier are masked at startup
    (`PersonalDataBackfill`). First names cannot be told from ordinary words, so they are only
    highlighted for moderators (`moderation/first-names.txt`): a report must not name the driver.
14. **Help that stays on the phone.** ✅ (Phase 9) The emergency numbers are built into the apps and the
    web bundle; a tap only opens the dialer. The report summary PDF is drawn on the device (web: the
    browser's print to PDF; Android `ReportSummaryPdf`; iOS `ReportSummaryPDF`) and written only where
    the user chooses: it is never uploaded and the app keeps no copy. It holds the description as the
    user typed it, contact data included, since it is the user's own document; it never holds the
    account or pseudonym. No QR code or signature (user decision, 2026-10-31).
    Dictation of the description uses on-device recognition only: Android's on-device recognizer (12+),
    iOS with `requiresOnDeviceRecognition`, and on the web only Google Chrome when `processLocally` is
    `available`. Where it is not, there is no microphone button, never a fallback to an online service.
15. **Time statistics by zone, never by taxi.** ✅ (Phase 10) `GET /stats/times` counts published problems of the
    last 12 months by weekday and 3-hour slot, for Tunisia, a governorate, a délégation or a municipality (never a
    quartier, never a taxi). A count under 5 is withheld (`<5` on screen): too few to mean anything. Each report is
    already on the map, so this is about not over-reading noise rather than secrecy.
16. **A badge for the vehicle, a QR code that only opens a public page.** ✅ (Phase 11) "Liked by passengers"
    (`TaxiSummaryDto.liked`) is computed from the published reports of the last 12 months: at least 8 praise reports
    from 5 devices, 80 % positive weighted by reliability, and no published problem of severity 4 or more
    (`taxistes.taxis.badge.*`). Like the rest of the summary it describes a vehicle, not a driver. Anyone can print a
    taxi's QR code (`/taxi/qr` on the web): it encodes only `/taxi?plate=…&qr=1`, a public page, and the passenger is
    asked to check the plate before reporting, so a code stuck in the wrong car cannot file a report by itself.

## Legal notes to validate before public launch

* Tunisian Organic Law 2004-63 on personal data (INPDP): a plate number can be personal data when
  linkable to a person. Publishing accusations tied to a plate carries defamation risk. Keep the
  public surface aggregate, moderate before publishing (`TAXISTES_REPORTS_AUTO_PUBLISH=false`
  once a moderation team exists), and document a takedown process.
* Declared identity documents (hashes of CIN numbers) are personal data under 2004-63 even
  hashed: include them in the INPDP declaration. A leaked pepper would let an attacker test CIN
  numbers against the hashes (8 digits), so the pepper must stay secret and rotation needs a plan.
* Keep this file and the DB schema comments in sync when adding any column that could identify
  a person.

## Checklist per release

- [ ] No plaintext IP, email or install id anywhere in DB dumps or logs.
- [ ] Public endpoints never return exact coordinates, descriptions or reporter ids
      (covered by `ReportApiIT`).
- [ ] EXIF stripped on any future image upload.
- [ ] `DELETE /me` leaves no row referencing the user.
- [ ] `TAXISTES_PEPPER`, `TAXISTES_JWT_JWK` and `TAXISTES_EMAIL_KEY` set (the app logs a WARN if not).
- [ ] Recovery e-mails and their codes never appear in logs (only the failure class is logged).
