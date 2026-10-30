package tn.taxistes.attestation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestAccounts;
import tn.taxistes.support.TestDeviceKey;
import tn.taxistes.support.TestcontainersConfiguration;

/** Plan §9.9: attestation required, verdict services faked at the HTTP boundary. */
@IntegrationTest
@Import(TestcontainersConfiguration.class)
class AttestationApiIT {

	static final String APP_ID = "TEAM123456.tn.taxistes.app";
	static final FakeVerdictServer VERDICTS;
	static final FakeAppAttest APPLE = new FakeAppAttest(APP_ID);

	static {
		try {
			VERDICTS = new FakeVerdictServer();
		}
		catch (Exception e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	@DynamicPropertySource
	static void attestation(DynamicPropertyRegistry registry) {
		registry.add("taxistes.attestation.required", () -> "true");
		registry.add("taxistes.attestation.test-mode", () -> "true");
		registry.add("taxistes.attestation.play.service-account-json", () -> VERDICTS.serviceAccountJson);
		registry.add("taxistes.attestation.play.api-url", VERDICTS::url);
		registry.add("taxistes.attestation.play.token-url", () -> VERDICTS.url() + "/token");
		registry.add("taxistes.attestation.apple.app-id", () -> APP_ID);
		registry.add("taxistes.attestation.apple.allow-development", () -> "false");
		registry.add("taxistes.attestation.apple.root-ca", APPLE::rootPem);
		registry.add("taxistes.attestation.turnstile.secret", () -> "turnstile-secret");
		registry.add("taxistes.attestation.turnstile.verify-url", () -> VERDICTS.url() + "/siteverify");
	}

	static final String REPORT = "{\"incidentType\":\"REFUSED_TO_STOP\",\"location\":{\"mode\":\"APPROXIMATE\","
			+ "\"point\":{\"lat\":36.80651,\"lon\":10.18149}}}";

	@Autowired
	MockMvc mvc;

	@Test
	void writesWithoutAttestationAreRefused() throws Exception {
		mvc.perform(report(REPORT).header("X-Client-Platform", "ANDROID"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("attestation.required"));

		String challenge = TestAccounts.challenge(mvc);
		mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON)
						.content(TestAccounts.registerJson(new TestDeviceKey(), challenge)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("attestation.required"));
	}

	@Test
	void playIntegrityTestTokenMustMatchTheBody() throws Exception {
		mvc.perform(report(REPORT).header("X-Play-Integrity", "debug-verdict:" + sha256Hex(REPORT)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PUBLISHED"));

		mvc.perform(report(REPORT).header("X-Play-Integrity", "debug-verdict:" + sha256Hex(REPORT + " ")))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("attestation.failed"));
	}

	@Test
	void playIntegrityVerdictsAreChecked() throws Exception {
		String hash = sha256Hex(REPORT);
		mvc.perform(report(REPORT).header("X-Play-Integrity", "ok:" + hash))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PUBLISHED"));

		// requestHash of another body, an old token, a device failing integrity, a token Google refuses
		for (String token : new String[] { "ok:" + sha256Hex("{}"), "stale:" + hash, "emulator:" + hash, "bad" }) {
			mvc.perform(report(REPORT).header("X-Play-Integrity", token))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value("attestation.failed"));
		}
	}

	@Test
	void aGoogleOutageIsA503WithRetryAfter() throws Exception {
		mvc.perform(report(REPORT).header("X-Play-Integrity", "boom"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(header().string("Retry-After", "30"))
				.andExpect(jsonPath("$.code").value("attestation.unavailable"));
	}

	@Test
	void webReportsNeedTurnstileAndStayPending() throws Exception {
		mvc.perform(report(REPORT).header("X-Client-Platform", "WEB").header("X-Turnstile-Token", "robot"))
				.andExpect(status().isForbidden());

		mvc.perform(report(REPORT).header("X-Client-Platform", "WEB")
						.header("X-Turnstile-Token", FakeVerdictServer.HUMAN))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING"));

		// the dummy token of Turnstile's test site key, accepted in test mode only
		mvc.perform(report(REPORT).header("X-Client-Platform", "WEB")
						.header("X-Turnstile-Token", TurnstileVerifier.TEST_TOKEN))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING"));
	}

	@Test
	void appAttestKeyIsAttestedOnceThenAsserts() throws Exception {
		FakeAppAttest.Device phone = APPLE.newDevice();
		String challenge = TestAccounts.challenge(mvc);
		String register = TestAccounts.registerJson(new TestDeviceKey(), challenge);
		mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON).content(register)
						.header("X-App-Attest-Key", phone.keyId)
						.header("X-App-Attest-Attestation",
								phone.attestation(sha256(register), AppAttestVerifier.AAGUID_PRODUCTION)))
				.andExpect(status().isCreated());

		String assertion = phone.assertion(sha256(REPORT), 1);
		mvc.perform(report(REPORT).header("X-App-Attest-Key", phone.keyId).header("X-App-Attest", assertion))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PUBLISHED"));

		// the same assertion again: the counter did not move
		mvc.perform(report(REPORT).header("X-App-Attest-Key", phone.keyId).header("X-App-Attest", assertion))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("attestation.failed"));

		// an assertion over another body
		mvc.perform(report(REPORT).header("X-App-Attest-Key", phone.keyId)
						.header("X-App-Attest", phone.assertion(sha256("{}"), 2)))
				.andExpect(status().isForbidden());

		mvc.perform(report(REPORT).header("X-App-Attest-Key", phone.keyId)
						.header("X-App-Attest", phone.assertion(sha256(REPORT), 3)))
				.andExpect(status().isCreated());
	}

	@Test
	void appAttestRejectsReplaysUnknownKeysAndDevelopmentKeys() throws Exception {
		FakeAppAttest.Device phone = APPLE.newDevice();
		String attestation = phone.attestation(sha256(REPORT), AppAttestVerifier.AAGUID_PRODUCTION);
		mvc.perform(report(REPORT).header("X-App-Attest-Key", phone.keyId).header("X-App-Attest-Attestation", attestation))
				.andExpect(status().isCreated());
		mvc.perform(report(REPORT).header("X-App-Attest-Key", phone.keyId).header("X-App-Attest-Attestation", attestation))
				.andExpect(status().isForbidden());

		FakeAppAttest.Device unknown = APPLE.newDevice();
		mvc.perform(report(REPORT).header("X-App-Attest-Key", unknown.keyId)
						.header("X-App-Attest", unknown.assertion(sha256(REPORT), 1)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("attestation.unknownKey"));

		FakeAppAttest.Device xcode = APPLE.newDevice();
		mvc.perform(report(REPORT).header("X-App-Attest-Key", xcode.keyId).header("X-App-Attest-Attestation",
						xcode.attestation(sha256(REPORT), AppAttestVerifier.AAGUID_DEVELOPMENT)))
				.andExpect(status().isForbidden());

		// signed by another root: not Apple
		FakeAppAttest.Device forged = new FakeAppAttest(APP_ID).newDevice();
		mvc.perform(report(REPORT).header("X-App-Attest-Key", forged.keyId).header("X-App-Attest-Attestation",
						forged.attestation(sha256(REPORT), AppAttestVerifier.AAGUID_PRODUCTION)))
				.andExpect(status().isForbidden());

		// genuine chain, but for another app
		FakeAppAttest.Device otherApp = APPLE.newDevice("TEAM999999.other.app");
		mvc.perform(report(REPORT).header("X-App-Attest-Key", otherApp.keyId).header("X-App-Attest-Attestation",
						otherApp.attestation(sha256(REPORT), AppAttestVerifier.AAGUID_PRODUCTION)))
				.andExpect(status().isForbidden());
	}

	private static MockHttpServletRequestBuilder report(String json) {
		return post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON).content(json);
	}

	private static byte[] sha256(String body) {
		return AttestationService.sha256(body.getBytes(StandardCharsets.UTF_8));
	}

	private static String sha256Hex(String body) {
		return HexFormat.of().formatHex(sha256(body));
	}
}
