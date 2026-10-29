# API contract

`openapi.yaml` is the single contract consumed by the Angular, Android and iOS clients. It is
generated from the running backend (springdoc), never hand-edited.

## Refresh the contract

```bash
cd backend && ./mvnw verify            # OpenApiExportIT writes target/openapi.yaml (needs Docker)
cp target/openapi.yaml ../api/openapi.yaml
```

(Or download the `openapi` artifact from the CI run.)

## Gazetteer files

`gazetteer-bundle.json` (the `GET /api/v1/areas/bundle` payload) and `area-lookup-fixture.json` (2017 points
placed by the server's `AreaLocator`) are exported by `GazetteerExportIT` into `backend/target/gazetteer/`.
Copy both here after every gazetteer data release (`infra/gazetteer/`). The apps ship the bundle, so AREA mode
works offline from the first launch, and their tests replay the fixture: a GPS fix must resolve to the same
area on the phone and on the server.

## Clients

| Client | How it uses the contract |
|---|---|
| Web (`web/`) | Types only: `npm run api:types` (openapi-typescript → `src/app/api/schema.d.ts`), hand-written services |
| Android (`android/`) | Retrofit + kotlinx.serialization generated at build time by the `openApiGenerate` Gradle task |
| iOS (`ios/`) | Hand-written Codable models |

## Conventions every client must follow

* Send `Accept-Language` (`en`, `fr`, `ar-TN`) on every request.
* Generate a random `X-Install-Id` once, keep it in local storage / Keychain / Keystore, send it
  on every request. Never derive it from a hardware identifier.
* Send `X-Client-Platform` (`IOS`, `ANDROID`, `WEB`).
* Treat any `application/problem+json` body as the error (schema `Problem`): show `detail`, branch on `code`.
* Locations: `{"mode":"APPROXIMATE","point":{…}}` (default; snap to 3 decimals before sending),
  `{"mode":"EXACT","point":{…}}`, or `{"mode":"AREA","areaCode":"…"}` with **no coordinates at all**
  (the server rejects them). Resolve a GPS fix to an area on the device, never on the server.
