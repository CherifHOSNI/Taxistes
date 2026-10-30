package tn.taxistes.attestation;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import tn.taxistes.common.TaxistesProperties;
import tools.jackson.databind.ObjectMapper;

/**
 * Cloudflare Turnstile for web writes. The visitor's IP is deliberately not forwarded to Cloudflare
 * ({@code remoteip} is optional): the widget already talks to them, we add nothing.
 */
@Component
class TurnstileVerifier {

	/** What Turnstile's always-passing test site key produces. */
	static final String TEST_TOKEN = "XXXX.DUMMY.TOKEN.XXXX";

	private final TaxistesProperties.Turnstile config;
	private final boolean testMode;
	private final RestClient http = VerdictHttp.client();
	private final ObjectMapper json;

	TurnstileVerifier(TaxistesProperties props, ObjectMapper json) {
		this.config = props.attestation().turnstile();
		this.testMode = props.attestation().testMode();
		this.json = json;
	}

	boolean enabled() {
		return config.configured() || testMode;
	}

	void verify(String token) {
		if (testMode && TEST_TOKEN.equals(token)) {
			return;
		}
		if (!config.configured()) {
			throw AttestationFailure.of("Turnstile is not configured");
		}
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("secret", config.secret());
		form.add("response", token);
		String body;
		try {
			body = http.post().uri(config.verifyUrl()).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
					.retrieve().body(String.class);
		}
		catch (RestClientResponseException | ResourceAccessException e) {
			throw AttestationFailure.unavailable("Turnstile", e);
		}
		if (!json.readTree(body).path("success").asBoolean(false)) {
			throw AttestationFailure.of("Turnstile: " + json.readTree(body).path("error-codes"));
		}
	}
}
