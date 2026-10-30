package tn.taxistes.attestation;

/** What vouched for a write request. Stored on reports; drives whether they need review first. */
public enum AttestationResult {
	/** Google Play Integrity: genuine app from Play, device meets device integrity. */
	PLAY_VERIFIED,
	/** Apple App Attest: genuine app on a genuine Apple device. */
	APP_ATTEST_VERIFIED,
	/** A web client that passed Turnstile: a human, probably, but nothing about the app. */
	CAPTCHA_ONLY,
	/** Nothing was checked (only possible while {@code taxistes.attestation.required} is off). */
	NONE;

	/** The request comes from one of our genuine apps. */
	public boolean isApp() {
		return this == PLAY_VERIFIED || this == APP_ATTEST_VERIFIED;
	}
}
