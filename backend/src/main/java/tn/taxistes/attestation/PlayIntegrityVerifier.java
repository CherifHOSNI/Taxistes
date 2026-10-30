package tn.taxistes.attestation;

import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import tn.taxistes.common.TaxistesProperties;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Google Play Integrity, standard requests. Android binds each token to one request by passing the hex
 * SHA-256 of the body as {@code requestHash}; Google decrypts the token and we check the verdict:
 * our package, recognised by Play, on a device that meets device integrity, issued less than a minute ago.
 */
@Component
class PlayIntegrityVerifier {

	/** Debug builds send this prefix plus the request hash (see the Android {@code FakeIntegrityTokens}). */
	static final String TEST_TOKEN_PREFIX = "debug-verdict:";
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(10);
	private static final Logger log = LoggerFactory.getLogger(PlayIntegrityVerifier.class);

	private final TaxistesProperties.Play config;
	private final boolean testMode;
	private final RestClient http = VerdictHttp.client();
	private final ObjectMapper json;
	private final GoogleAccessTokens accessTokens;

	PlayIntegrityVerifier(TaxistesProperties props, ObjectMapper json) {
		this.config = props.attestation().play();
		this.testMode = props.attestation().testMode();
		this.json = json;
		this.accessTokens = config.configured()
				? new GoogleAccessTokens(config.serviceAccountJson(), config.tokenUrl(), http, json)
				: null;
	}

	boolean enabled() {
		return config.configured() || testMode;
	}

	void verify(String token, byte[] bodyHash) {
		String expectedHash = HexFormat.of().formatHex(bodyHash);
		if (testMode && token.startsWith(TEST_TOKEN_PREFIX)) {
			if (!token.substring(TEST_TOKEN_PREFIX.length()).equals(expectedHash)) {
				throw AttestationFailure.of("Play test token for another request");
			}
			return;
		}
		if (accessTokens == null) {
			throw AttestationFailure.of("Play Integrity is not configured");
		}
		check(decode(token).path("tokenPayloadExternal"), expectedHash);
	}

	private JsonNode decode(String token) {
		try {
			String body = http.post()
					.uri(config.apiUrl() + "/v1/{package}:decodeIntegrityToken", config.packageName())
					.headers(h -> h.setBearerAuth(accessTokens.token()))
					.contentType(MediaType.APPLICATION_JSON)
					.body(json.writeValueAsString(Map.of("integrity_token", token)))
					.retrieve()
					.body(String.class);
			return json.readTree(body);
		}
		catch (RestClientResponseException e) {
			HttpStatusCode status = e.getStatusCode();
			if (status.value() == 400) {
				throw AttestationFailure.of("Google refused the token: " + status);
			}
			if (status.value() == 401 || status.value() == 403) {
				log.error("Play Integrity rejected our credentials ({}): check the service account", status);
			}
			throw AttestationFailure.unavailable("Play Integrity", e);
		}
		catch (ResourceAccessException e) {
			throw AttestationFailure.unavailable("Play Integrity", e);
		}
	}

	private void check(JsonNode payload, String expectedHash) {
		JsonNode request = payload.path("requestDetails");
		if (!config.packageName().equals(request.path("requestPackageName").asString(""))) {
			throw AttestationFailure.of("Play token for another package");
		}
		if (!expectedHash.equals(request.path("requestHash").asString(""))) {
			throw AttestationFailure.of("Play token for another request");
		}
		Instant issued = Instant.ofEpochMilli(request.path("timestampMillis").asLong(0));
		Instant now = Instant.now();
		if (issued.isBefore(now.minus(config.maxTokenAge())) || issued.isAfter(now.plus(CLOCK_SKEW))) {
			throw AttestationFailure.of("Play token issued at " + issued);
		}
		if (!"PLAY_RECOGNIZED".equals(payload.path("appIntegrity").path("appRecognitionVerdict").asString(""))) {
			throw AttestationFailure.of("App not recognised by Play");
		}
		boolean deviceOk = false;
		for (JsonNode verdict : payload.path("deviceIntegrity").path("deviceRecognitionVerdict").values()) {
			deviceOk |= "MEETS_DEVICE_INTEGRITY".equals(verdict.asString(""));
		}
		if (!deviceOk) {
			throw AttestationFailure.of("Device does not meet device integrity");
		}
	}
}
