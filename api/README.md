# API contract

`openapi.yaml` is the single contract consumed by the Angular, Android and iOS clients. It is
generated from the running backend (springdoc), never hand-edited.

## Refresh the contract

```bash
cd backend && ./mvnw verify            # OpenApiExportIT writes target/openapi.yaml (needs Docker)
cp target/openapi.yaml ../api/openapi.yaml
```

(Or download the `openapi` artifact from the CI run.)

## Generate clients

```bash
# Angular (web/)
npx @openapitools/openapi-generator-cli generate -i api/openapi.yaml -g typescript-angular \
  -o web/src/app/api --additional-properties=providedIn=root,withInterfaces=true

# Android (android/) — Retrofit + kotlinx.serialization
npx @openapitools/openapi-generator-cli generate -i api/openapi.yaml -g kotlin \
  -o android/api --additional-properties=library=jvm-retrofit2,serializationLibrary=kotlinx_serialization,packageName=tn.taxistes.api

# iOS (ios/) — URLSession, async/await
npx @openapitools/openapi-generator-cli generate -i api/openapi.yaml -g swift6 \
  -o ios/TaxistesAPI --additional-properties=projectName=TaxistesAPI,responseAs=AsyncAwait
```

## Conventions every client must follow

* Send `Accept-Language` (`en`, `fr`, `ar-TN`) on every request.
* Generate a random `X-Install-Id` once, keep it in local storage / Keychain / Keystore, send it
  on every request. Never derive it from a hardware identifier.
* Send `X-Client-Platform` (`IOS`, `ANDROID`, `WEB`).
* Treat any `application/problem+json` body as the error: show `detail`, branch on `code`.
