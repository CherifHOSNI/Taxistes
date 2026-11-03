# Taxistes — Android

Kotlin, Jetpack Compose, MapLibre Native. minSdk 26, targetSdk 36, compileSdk 37 (needed by the current
AndroidX libraries). French, Tunisian Arabic (right-to-left) and English, switchable in the app.

## Build and run

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home   # Gradle/AGP don't run on JDK 27
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
./gradlew installDebug                     # debug build talks to http://10.0.2.2:8080/ (the host, from the emulator)
./gradlew installDebug -Ptaxistes.apiBaseUrl.debug=http://10.0.2.2:8081/   # another backend port
```

`local.properties` (gitignored) holds `sdk.dir`. An emulator: `emulator -avd taxistes36 -no-window`
(API 36, Google Play image, created with `avdmanager`).

## Tests

```bash
./gradlew testDebugUnitTest        # JVM: gazetteer parity (2017 server points), AREA sends no coordinates, attestation
./gradlew connectedDebugAndroidTest -Ptaxistes.apiBaseUrl.debug=http://10.0.2.2:8081/
```

The instrumented tests use the real Keystore, then run sign-up, an AREA report, withdraw, recovery and erase
against a running backend. They skip the backend part when it cannot be reached. Start that backend with
`TAXISTES_REPORTS_MAX_PER_HOUR_PER_IP=1000`.

## How it is built

- **API client** generated at build time from `../api/openapi.yaml` (`openApiGenerate`, Retrofit +
  kotlinx.serialization) into `build/generated/openapi`. Never edit it; regenerate the contract instead.
- **Identity** (`identity/`): EC P-256 key in the Android Keystore (StrongBox when present), signs
  `"taxistes-auth-v1:" + challenge`. A new key for every sign-up or recovery. The refresh token is
  AES-GCM-encrypted with another Keystore key; the access token only lives in memory. Nothing is backed up.
- **Play Integrity** (`integrity/`, §9.10): standard requests, the token bound to the SHA-256 of the exact
  body, sent as `X-Play-Integrity` on `POST /reports`, `/auth/device/register` and `/auth/recover`. Debug
  builds send a fake token; release builds need `taxistes.cloudProjectNumber` (Play Console's Cloud project).
  The server does not verify it yet (Phase 6).
- **Offline outbox** (`data/Outbox.kt`): a report sent without network is kept on the phone and sent by
  WorkManager once connected (retries on 429/5xx, dropped on a permanent refusal such as a 400). The
  integrity token is requested at send time.
- **Gazetteer** (`geo/`): `../api/gazetteer-bundle.json` is copied into the APK; a newer bundle is downloaded
  with `If-None-Match` and cached in `filesDir`. `AreaIndex` resolves a point with the server's rules (see
  `GET /areas/bundle`), so AREA mode never sends coordinates. Area search folds accents and Arabic variants
  like the server.
- **Map**: clustered points coloured by severity, a server-side density heatmap, and areas shaded from
  `/stats/areas` with the bundle's polygons. Release builds read the self-hosted base map
  (`taxistes.mapStyleUrl.release`, `{lang}` replaced by `fr`, `ar` or `en`); debug builds read OpenFreeMap.
- **Language**: `AppCompatDelegate.setApplicationLocales` (per-app locales, backported below Android 13).
  Resources live in `values/` (en), `values-fr/` and `values-ar/`; the API gets `en | fr | ar-TN`.
- No DI framework, no Room: `AppContainer` wires ~15 objects, and ~900 areas index faster in memory than in
  SQLite.
