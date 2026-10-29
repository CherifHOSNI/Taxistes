# Taxistes iOS

Native SwiftUI app (iOS 17+, iPhone), same features as the web client: map, four-step report, taxi lookup, optional anonymous account. Languages: fr, en, Tunisian Arabic (right to left).

## Build

Needs Xcode 26+ and [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`). The `.xcodeproj` is generated, not committed.

```sh
cd ios
xcodegen generate
open Taxistes.xcodeproj        # or:
xcodebuild -scheme Taxistes -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build build
```

The Debug build calls `http://localhost:8080` (the simulator reaches the Mac's localhost). Set `TAXISTES_API_BASE_URL` in `project.yml` to change that, or set it as a launch environment variable in the scheme.

## Tests

```sh
# Unit tests: offline, no backend needed
xcodebuild -scheme Taxistes -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build test -only-testing:TaxistesTests

# Plus the backend and UI tests, against a running backend
TEST_RUNNER_TAXISTES_IT_BASE_URL=http://localhost:8080 \
  xcodebuild -scheme Taxistes -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build test
```

The backend tests cover:
- device registration, refresh, login and recovery, with real ES256 signatures;
- own reports;
- AREA reports;
- the gazetteer ETag;
- a parity check: the same point is placed in the same area on the phone and on the server, across Greater Tunis.

They send many reports. Start the backend with `TAXISTES_REPORTS_MAX_PER_HOUR_PER_IP=1000`, and preferably against a throwaway database.

## Layout

| Path | Contents |
|---|---|
| `Taxistes/Core/API` | Hand-written `Codable` models matching the backend DTOs, `APIClient` (headers, bearer, 401 retry, problem details) |
| `Taxistes/Core/Identity` | Device key (Secure Enclave, or software key in the Keychain on the simulator), `Session`, App Attest |
| `Taxistes/Core/Geo` | Gazetteer bundle cache and on-device point → area lookup (mirrors `AreaLocator`), ~100 m snapping |
| `Taxistes/Core` | `Localizer` (in-app language switch), plate normalisation, offline outbox, recent taxi lookups |
| `Taxistes/Features` | Screens: map, report flow, taxi, account, about, onboarding |
| `Taxistes/Resources` | `Localizable.xcstrings` (fr/en/ar), assets |

## Privacy choices in the client

- **Location:**
  - APPROXIMATE is snapped to the 0.001° grid on the phone, before sending.
  - AREA sends only an area code. "Find my area from my position" resolves the GPS fix against the cached gazetteer on the phone.
  - Area search runs offline, so the search text never leaves the phone.
- **Device key:** generated in the Secure Enclave. Its Keychain blob is `ThisDeviceOnly`, so it is not in backups and not synced. The refresh token lives in the Keychain; the access token only in memory.
- **Install id:** `X-Install-Id` is kept in UserDefaults on purpose: reinstalling the app gives a new one.
- **On-phone data:** taxi lookup history and the offline outbox stay on the phone (Application Support).
- **Tracking:** no analytics, no crash reporter, no push.

## Not done yet

- **App Attest:** the client sends `X-App-Attest-Key` plus `X-App-Attest-Attestation` (first write) or `X-App-Attest` (later writes), computed over SHA-256 of the body. The server doesn't verify them yet (Phase 6). The simulator doesn't support App Attest. Signing with a team and the `appattest-environment` entitlement for production is needed before TestFlight.
- **Map tiles:** OpenFreeMap until the Tunisia PMTiles are self-hosted (see TODO.md).
- **Server features not built yet:** driver descriptors (§9.13), `GET /taxis/{id}/reports` (§9.12) and flagging a report.
