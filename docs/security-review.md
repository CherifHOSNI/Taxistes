# Security review of the production configuration (2026-10-30)

Scope: what runs in production, meaning the backend under `SPRING_PROFILES_ACTIVE=prod` and the web container
(nginx). The code paths were reviewed in their own phases. The deployment itself (TLS proxy, VPS) is not
built yet, see the open points.

## Verified by running it

- **Backend, `prod` profile**, started from the jar against a throw-away database:
  - with development settings it refuses to start (`ProductionStartupCheck`, `AttestationStartupCheck`) and lists
    every problem: default pepper, no JWT key, no e-mail key, default database password, `http://localhost` CORS
    origin, attestation off or a verifier missing;
  - with real settings it starts. `/swagger-ui.html` and `/v3/api-docs` answer 404, `/actuator/health` returns
    only `{"status":"UP"}`, errors carry no stack trace or exception message, and unknown routes are denied (401).
- **Web container** (`docker build web`), with the self-hosted base map mounted on `/tiles/`, in Arabic on a phone
  viewport. The browser hits no CSP violation and makes **no request to a third party**: tiles, glyphs, sprites
  and the RTL plugin are all same-origin. Range requests on `tunisia.pmtiles` answer 206.

## Changes made

| Finding | Change |
|---|---|
| Development secrets only logged a WARN in production (ephemeral JWT key, so everyone was signed out at each restart; default pepper; e-mail key derived from the pepper) | `ProductionStartupCheck` refuses to start under `prod` |
| `trust-proxy` off behind the proxy: every visitor shares one rate-limit bucket | required under `prod` (`application-prod.yml` defaults it to true) |
| Swagger UI and `/v3/api-docs` public | disabled in `application-prod.yml`, and checked at startup |
| Default database password accepted | refused under `prod` |
| CORS origins could list `http://` or localhost | only `https://` public origins under `prod` |
| Health details, stack traces and messages in errors | `never` in `application-prod.yml` |
| MapLibre worker and RTL plugin (file names without a hash) cached for a year as "immutable": an upgrade would have left old workers in browsers | `/maplibre/` is revalidated (`no-cache`) |
| The RTL plugin, needed for Arabic map labels, is run by MapLibre's worker with `eval`, which the page CSP forbids | the worker gets its own CSP, which allows `eval` inside the worker only (no DOM, it evaluates only what it fetches from `/maplibre/`). The page keeps `script-src 'self'` |
| No route for the self-hosted tiles | `location ^~ /tiles/` in nginx (mounted volume, correct types, one-day cache) |

## Already in place (checked, unchanged)

- Backend image runs as an unprivileged user. The web image is `nginx-unprivileged`, with `server_tokens off`.
- The `spring-boot-docker-compose` plugin is not packaged in the jar.
- nginx logs no client address. The API stores IPs only as a daily-salted HMAC.
- Strict page CSP: no inline script, `frame-ancestors 'none'`, Turnstile as the only third party, and only on
  the forms that write. Also `Referrer-Policy: no-referrer`, `nosniff`, and a restrictive `Permissions-Policy`.
- The API sends `X-Frame-Options: DENY`, `nosniff` and `Cache-Control: no-store`. Staff accounts use password +
  TOTP, lock out after failed logins, and get 2 h tokens on their own filter chain.

## Deployment (2026-11-03, `infra/prod`)

Caddy is the TLS front end and the only published container. Run locally end to end (see its README):

- HSTS (two years, subdomains), no `Server` header, `http` redirected to `https`.
- One rate-limit bucket per visitor, through the web domain (Caddy → nginx → API) as through the API domain
  (Caddy → API). A forged `X-Forwarded-For` is ignored, and another client keeps its own bucket.
- Caddy's access log keeps neither the address nor the headers nor the query string. nginx's never had them.
- `ADMIN_ALLOW` restricts `/api/v1/admin/*` at the proxy (everyone by default).
- Backups: `pg_dump` encrypted with `age` for a key that never sits on the server, then copied off the VPS.
- Found while running it: an empty `SPRING_MAIL_HOST` made Spring build an SMTP client for localhost, and the
  mail health check then marked the API down. A blank host now counts as unset, and health ignores SMTP.

## Open points (in TODO.md)

- **Rate limits in memory**: one instance only (already listed).
- **Key rotation** for the JWT, e-mail and pepper keys is impossible (already listed).
- **Backups** of PostgreSQL: to define with the hosting (encrypted, off the VPS).
- The staff bootstrap link is written once to the logs: production logs must not be shared.
