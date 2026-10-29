# Taxistes — web

Angular 22 (standalone components, signals, zoneless) · MapLibre GL 6 · Transloco · PWA.
Three languages at runtime: `fr` (default), `en`, `ar-TN` (right-to-left).

## Run

```bash
export PATH="/opt/homebrew/opt/node@24/bin:$PATH"   # Node 24 (Homebrew keg)
npm ci
npm start                     # http://localhost:4200, proxies /api to localhost:8080 (proxy.conf.json)
```

The backend must be running (`cd ../backend && ./mvnw spring-boot:run`).

## Test

```bash
npm test                      # unit tests (Vitest)
npm run e2e                   # Playwright: report flow in 3 languages, RTL, full account flow
```

`npm run e2e` needs the backend, and every run sends several reports from the same address, so start it
with `TAXISTES_REPORTS_MAX_PER_HOUR_PER_IP=1000`. Point the tests at another server with
`E2E_BASE_URL=http://localhost:8088`. The tests fail on any browser console error.

## Layout

| Path | What |
|---|---|
| `src/app/api/` | `schema.d.ts` generated from `../api/openapi.yaml` (`npm run api:types`, checked in CI) and thin `HttpClient` wrappers |
| `src/app/account/` | Device identity: non-extractable WebCrypto P-256 key in IndexedDB, session (refresh → re-sign a challenge), account page |
| `src/app/core/` | Interceptor (`Accept-Language`, `X-Install-Id`, `X-Client-Platform: WEB`, bearer only on `/me` and report submission), language + RTL, reference data |
| `src/app/map/` | Clustered points and density heatmap, type and period filters |
| `src/app/report/` | Report form with pin picker, public report card |
| `src/app/taxi/` | Public taxi lookup |
| `public/i18n/` | UI strings. Incident-type and governorate names come from the API |

## Deploy

`Dockerfile` builds the app into an unprivileged nginx image that proxies `/api` to the backend, sends a
strict CSP and logs no client address. Settings come from the environment:

| Variable | Default | Purpose |
|---|---|---|
| `API_UPSTREAM` | `http://backend:8080` | Backend base URL |
| `MAP_STYLE_URL` | OpenFreeMap "liberty" | MapLibre style. **Must be the self-hosted Tunisia tiles before launch** |
| `MAP_ORIGINS` | `https://tiles.openfreemap.org` | Origins allowed by the CSP for tiles, glyphs and sprites |

`docker compose -f infra/docker-compose.yml --profile full up --build` serves it on <http://localhost:8088>.
