package tn.taxistes.attestation;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import org.springframework.stereotype.Service;

import jakarta.servlet.http.HttpServletRequest;
import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;

/**
 * Checks the attestation of a write request (plan §9.10). The first header present among Play Integrity,
 * App Attest and Turnstile decides; a verifier that is not configured ignores its header. A token that
 * fails is always a 403, and a request with nothing a 403 too once {@code required} is on.
 */
@Service
public class AttestationService {

	public static final String PLAY_INTEGRITY_HEADER = "X-Play-Integrity";
	public static final String APP_ATTEST_KEY_HEADER = "X-App-Attest-Key";
	public static final String APP_ATTEST_ATTESTATION_HEADER = "X-App-Attest-Attestation";
	public static final String APP_ATTEST_ASSERTION_HEADER = "X-App-Attest";
	public static final String TURNSTILE_HEADER = "X-Turnstile-Token";

	private final PlayIntegrityVerifier play;
	private final AppAttestVerifier appAttest;
	private final TurnstileVerifier turnstile;
	private final boolean required;

	AttestationService(PlayIntegrityVerifier play, AppAttestVerifier appAttest, TurnstileVerifier turnstile,
			TaxistesProperties props) {
		this.play = play;
		this.appAttest = appAttest;
		this.turnstile = turnstile;
		this.required = props.attestation().required();
	}

	/** Call from the controller of an endpoint matched by {@link AttestedBodyFilter#isAttested}. */
	public AttestationResult verify(HttpServletRequest request) {
		byte[] bodyHash = sha256(AttestedBodyFilter.body(request));

		String playToken = header(request, PLAY_INTEGRITY_HEADER);
		if (playToken != null && play.enabled()) {
			play.verify(playToken, bodyHash);
			return AttestationResult.PLAY_VERIFIED;
		}
		String keyId = header(request, APP_ATTEST_KEY_HEADER);
		if (keyId != null && appAttest.enabled()) {
			String attestation = header(request, APP_ATTEST_ATTESTATION_HEADER);
			String assertion = header(request, APP_ATTEST_ASSERTION_HEADER);
			if (attestation != null) {
				appAttest.attest(keyId, attestation, bodyHash);
			}
			else if (assertion != null) {
				appAttest.assertion(keyId, assertion, bodyHash);
			}
			else {
				throw AttestationFailure.of("App Attest key without attestation or assertion");
			}
			return AttestationResult.APP_ATTEST_VERIFIED;
		}
		String captcha = header(request, TURNSTILE_HEADER);
		if (captcha != null && turnstile.enabled()) {
			turnstile.verify(captcha);
			return AttestationResult.CAPTCHA_ONLY;
		}
		if (required) {
			throw ApiException.forbidden("attestation.required");
		}
		return AttestationResult.NONE;
	}

	private static String header(HttpServletRequest request, String name) {
		String value = request.getHeader(name);
		return value == null || value.isBlank() ? null : value.strip();
	}

	static byte[] sha256(byte[] bytes) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(bytes);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
