# Production on one VPS

Docker Compose behind Caddy (TLS by Let's Encrypt). Plan §4 and `docs/security-review.md`.

```
internet ──443──▶ caddy ─┬─ $DOMAIN ──────▶ web (nginx: app, /tiles, /api ─▶ backend)
                         └─ $API_DOMAIN ──▶ backend (native apps)        backend ─▶ db (internal network)
```

| File | What |
|---|---|
| `compose.yml` | db, backend, web, caddy. Only Caddy publishes ports; the database network is `internal` |
| `Caddyfile` | TLS, HSTS, no `Server` header, access log without address, headers or query string, optional `ADMIN_ALLOW` |
| `.env.example` | every setting, to copy to `.env` (`chmod 600`) |
| `backup.sh` | `pg_dump`, encrypted with `age` for a key kept off the server, copied off the VPS with `rclone` |
| `../load/rate-limits.js` | k6 test of the read latency and of the write caps (staging only) |

## Install

On a fresh Debian/Ubuntu VPS with Docker, `age` and `rclone` (`apt install age rclone`), with DNS A/AAAA
records for `$DOMAIN` and `$API_DOMAIN` pointing at it, and ports 80 and 443 open:

```sh
git clone … taxistes && cd taxistes
cp infra/prod/.env.example infra/prod/.env && chmod 600 infra/prod/.env
```

Fill in `.env`. The secrets are generated on the server:

```sh
openssl rand -base64 24          # DB_PASSWORD
openssl rand -base64 48          # TAXISTES_PEPPER (32 characters at least; never change it afterwards)
openssl rand -base64 32          # TAXISTES_EMAIL_KEY
docker run --rm -v "$PWD/backend":/b -w /b eclipse-temurin:25-jdk \
  ./mvnw -q compile exec:java -Dexec.mainClass=tn.taxistes.security.JwtKeyGenerator   # TAXISTES_JWT_JWK
```

The attestation settings come from Google Play Console (service account), the Apple developer team and
Cloudflare Turnstile (TODO.md "Attestation des appareils"). Under the `prod` profile the API refuses to start
while one is missing, and lists them in its log.

Build the base map once, for the public URL it will be served from, then start:

```sh
TILES_URL=https://taxistes.tn/tiles infra/tiles/build.sh
docker compose -f infra/prod/compose.yml --env-file infra/prod/.env up -d --build
docker compose -f infra/prod/compose.yml --env-file infra/prod/.env logs -f backend   # first admin's setup link
```

Updates: `git pull`, then the same `up -d --build`. Flyway migrates the database at start.

## Backups

Create the key pair **on your own computer**, keep `backup.key` there (and a copy somewhere safe), and put only
the public key on the server:

```sh
age-keygen -o backup.key        # prints "Public key: age1…" → BACKUP_AGE_RECIPIENT
```

Then `rclone config` a remote (any provider, outside the VPS host) and set `BACKUP_REMOTE`. Nightly cron:

```cron
15 3 * * * cd /opt/taxistes && infra/prod/backup.sh >> /var/log/taxistes-backup.log 2>&1
```

Restore (on the server, after copying `backup.key` there for the duration of the restore only):

```sh
age -d -i backup.key taxistes-….dump.age \
  | docker compose -f infra/prod/compose.yml --env-file infra/prod/.env exec -T db \
    pg_restore --clean --if-exists --no-owner -U taxistes -d taxistes
```

## Addresses and logs

- Caddy is the only container reachable from outside, so the `X-Forwarded-For` it writes is the only one the
  API sees: a forged header from a visitor is dropped by Caddy. nginx takes the visitor's address from it
  (`set_real_ip_from` = the `edge` network) and passes it on; the API hashes it with a daily salt for the rate
  limits and never stores it.
- No log holds an address: Caddy's filter deletes it (with the headers and the query string, where searched
  plates would be), nginx's format has none.
- `ADMIN_ALLOW` narrows `/api/v1/admin/*` to some networks (a VPN, an office); others get 404.
- The rate limits live in the API's memory: run one backend instance only (TODO.md).

## Try it locally

`localhost` gets a certificate from Caddy's internal CA, so the whole chain can run on a laptop. The `prod`
profile needs real attestation credentials, so the local try uses the default profile:

```sh
cd infra/prod && mkdir -p .smoke        # gitignored
# .smoke/.env: DOMAIN=localhost, API_DOMAIN=api.localhost, ACME_EMAIL=dev@example.org, the secrets above,
#              SPRING_PROFILES_ACTIVE=default, TAXISTES_ATTESTATION_REQUIRED=false,
#              TILES_DIR=<tiles built with TILES_URL=https://localhost/tiles>
docker compose -p taxistes-smoke -f compose.yml --env-file .smoke/.env up -d --build --wait
curl -k -I https://localhost/                                    # HSTS, CSP
docker run --rm -i --network host -e BASE_URL=https://localhost -e INSECURE=1 \
  grafana/k6:1.3.0 run - < ../load/rate-limits.js
docker compose -p taxistes-smoke -f compose.yml --env-file .smoke/.env down -v
```

Checked this way on 2026-11-03 (Colima): HSTS and CSP on the web domain, `http` redirected to `https`, `/api`
through nginx and through the API domain, `/tiles/` ranges (206), `/api/v1/admin/*` refused outside
`ADMIN_ALLOW`, one rate-limit bucket per visitor whichever domain they use, a forged `X-Forwarded-For` ignored,
another client keeping its own bucket, no address in Caddy's or nginx's log, k6 thresholds met (reads p95
25 ms at 50 req/s), and a backup decrypted and restored into an empty database.
