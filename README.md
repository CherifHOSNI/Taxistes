# Taxistes

Report abusive taxi drivers in Tunisia — anonymously — and see where incidents cluster.
English · Français · تونسي.

| Component | Stack | Status |
|---|---|---|
| `backend/` | Java 25 · Spring Boot 4 · PostgreSQL 16 + PostGIS | **Phase 2 done** — reporting API, map queries, taxi lookup, i18n, rate limiting, anonymous device accounts |
| `web/` | Angular 22 · MapLibre GL · PWA | **Phase 3 done** — map, report form, taxi lookup, anonymous account, fr/en/ar-TN with RTL ([`web/README.md`](web/README.md)) |
| `android/` | Kotlin · Jetpack Compose · MapLibre | planned (Phase 4) |
| `ios/` | Swift · SwiftUI · MapLibre | planned (Phase 5) |
| `api/` | OpenAPI contract shared by all clients | exported by the backend build |
| `infra/` | Docker Compose, Nginx, Caddy, map tiles | local compose; production behind Caddy with self-hosted tiles and encrypted backups ([`infra/prod`](infra/prod/README.md)) |

Design principles are in [`docs/privacy-design.md`](docs/privacy-design.md): no account needed to
report, no personal data required ever, locations coarsened to ~100 m, no third-party trackers.

## Quick start (backend)

Prerequisites: JDK 25 (JDK 27 works), Docker Desktop or Colima. Maven is bundled (`./mvnw`).

```bash
# 1. database
docker compose -f infra/docker-compose.yml up -d db

# 2. API (also auto-starts the compose file if the db is down)
cd backend && ./mvnw spring-boot:run
```

Then:

```bash
# taxonomy in Tunisian dialect
curl -s -H 'Accept-Language: ar-TN' localhost:8080/api/v1/incident-types | jq

# anonymous report at Avenue Bourguiba — governorate is derived server-side
curl -s -X POST localhost:8080/api/v1/reports \
  -H 'Content-Type: application/json' -H 'X-Install-Id: demo' \
  -d '{"incidentType":"REFUSED_TO_STOP","plate":"123 تونس 4567","location":{"lat":36.8065,"lon":10.1815}}' | jq

# what the map sees (coarsened GeoJSON) and the density grid
curl -s 'localhost:8080/api/v1/reports?bbox=10.0,36.7,10.4,36.95' | jq
curl -s 'localhost:8080/api/v1/reports/heatmap?bbox=10.0,36.7,10.4,36.95&zoom=12' | jq

# history of one taxi
curl -s 'localhost:8080/api/v1/taxis/lookup?plate=123TU4567' | jq
```

Accounts are optional and anonymous (device key pair + a random pseudonym with a Tunisian flavour, e.g. "Jasmin_Tranquille_42", which the user may replace with one of their own; pseudonyms are public, hold no spaces and pass an insult filter, `backend/src/main/resources/moderation/insults.txt`). A client:

1. `POST /api/v1/auth/challenge` → a single-use nonce (2 min).
2. Signs the UTF-8 string `taxistes-auth-v1:<challenge>` with its P-256 key (ECDSA/SHA-256; raw `r||s` or
   DER, base64url) and calls `POST /api/v1/auth/device/register` with its public JWK. The answer holds a
   15-minute ES256 access token, a rotating refresh token, the pseudonym and the **recovery code, shown once**.
3. Later: `POST /auth/device/login` (new challenge + signature), `POST /auth/refresh`, `POST /auth/logout`.
4. Signed in: `GET|PATCH|DELETE /me`, `/me/devices`, `/me/reports` (list / withdraw), `/me/recovery-code`,
   `/me/recovery/email` (optional, verified by an e-mailed code). A lost phone comes back with
   `POST /auth/recover` (recovery code or e-mailed code), which signs every other device out.

Swagger UI: <http://localhost:8080/swagger-ui.html> · Health: <http://localhost:8080/actuator/health>

Full stack in containers: `docker compose -f infra/docker-compose.yml --profile full up --build` (web app on
<http://localhost:8088>).

Web app in development: `cd web && npm ci && npm start` → <http://localhost:4200> (see [`web/README.md`](web/README.md)).

## Configuration

Everything is an environment variable (12-factor); defaults suit local development only.

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | local compose db | PostgreSQL + PostGIS |
| `TAXISTES_PEPPER` | `dev-pepper-change-me` | HMAC key for install ids / IPs. **Set in production.** |
| `TAXISTES_JWT_JWK` | *(ephemeral key)* | EC P-256 JWK for tokens. Generate: `./mvnw -q compile exec:java -Dexec.mainClass=tn.taxistes.security.JwtKeyGenerator` |
| `TAXISTES_EMAIL_KEY` | *(derived from pepper)* | 32-byte AES key, base64, encrypting recovery e-mails. Generate: `openssl rand -base64 32`. **Set in production.** |
| `SPRING_MAIL_HOST` (+ `_PORT`, `_USERNAME`, `_PASSWORD`) | *(unset)* | SMTP for recovery codes. Unset = e-mail recovery answers 503; recovery codes still work |
| `TAXISTES_MAIL_FROM` | `no-reply@taxistes.tn` | Sender of recovery e-mails |
| `TAXISTES_AUTH_MAX_PER_HOUR_PER_IP` | `60` | Cap on `/auth/*` calls per network |
| `TAXISTES_CORS_ORIGINS` | `http://localhost:4200` | Comma-separated web origins |
| `TAXISTES_TRUST_PROXY` | `false` | Honour `X-Forwarded-For` (only behind your own proxy) |
| `TAXISTES_REPORTS_AUTO_PUBLISH` | `true` | `false` = reports wait for moderation |
| `TAXISTES_REPORTS_MAX_PER_HOUR_PER_IP` / `_PER_INSTALL` | `20` / `10` | Submission caps |

## Tests

```bash
cd backend && ./mvnw verify
```

Unit tests always run. Integration tests (`*IT`) start a real `postgis/postgis` container via
Testcontainers and are **skipped automatically when Docker is unavailable**; CI runs them all.
`OpenApiExportIT` writes the live contract to `backend/target/openapi.yaml` — copy it to
`api/openapi.yaml` to regenerate clients (see [`api/README.md`](api/README.md)).

## API conventions

* Base path `/api/v1`. Errors are RFC 9457 `application/problem+json` with a stable `code`
  (e.g. `report.otherDescription.required`) and a `detail` in the caller's language.
* `Accept-Language: en | fr | ar-TN` — plain `ar` is served the Tunisian strings.
* Clients send `X-Install-Id` (random id generated once per install) and
  `X-Client-Platform: IOS | ANDROID | WEB`.
* Public endpoints never return exact coordinates, free text, or reporter identity.

## Roadmap

1. ~~Scaffold~~ 2. ~~Core reporting API~~ 3. ~~Identity (device keypair, pseudonyms, recovery)~~ 4. ~~Angular web~~
5. Android 6. iOS 7. Moderation & abuse (staff accounts, flags, App Attest / Play Integrity)
8. Hardening & launch (self-hosted Tunisia tiles, retention jobs, legal review)

## Data attribution

Governorate boundaries: [geoBoundaries](https://www.geoboundaries.org) (gbOpen, TUN ADM1), ODbL 1.0.
Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.

## Licence

Code: [GNU AGPL v3.0 or later](LICENSE). A modified version run as a public service must publish its source.
