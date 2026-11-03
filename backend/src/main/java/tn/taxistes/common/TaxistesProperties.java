package tn.taxistes.common;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** All application-specific settings (bound from the {@code taxistes.*} prefix). */
@ConfigurationProperties(prefix = "taxistes")
public record TaxistesProperties(Security security, Reports reports, Auth auth, Attestation attestation, Staff staff,
		Moderation moderation, Taxis taxis, Retention retention, Rights rights, Evidence evidence) {

	public record Security(String pepper, boolean trustProxy, List<String> corsAllowedOrigins, Jwt jwt,
			String emailKey) {

		public static final String DEFAULT_PEPPER = "dev-pepper-change-me";

		public boolean usesDefaultPepper() {
			return DEFAULT_PEPPER.equals(pepper);
		}
	}

	public record Jwt(String jwk) {
	}

	/** {@code withdrawWindow}: how long after sending its author can still take a report back. */
	public record Reports(boolean autoPublish, int maxPerHourPerIp, int maxPerHourPerInstall, Duration withdrawWindow) {
	}

	public record Auth(Duration accessTokenTtl, Duration refreshTokenTtl, Duration challengeTtl,
			Duration emailCodeTtl, int maxPerHourPerIp, String mailFrom) {
	}

	/**
	 * Device attestation on write endpoints (plan §9.10). A verifier without configuration ignores its
	 * header; a configured one rejects a bad token. {@code required} also rejects requests carrying none.
	 */
	public record Attestation(boolean required, boolean testMode, Play play, Apple apple, Turnstile turnstile) {
	}

	/** Google Play Integrity: {@code serviceAccountJson} is the key file of the Cloud project linked in Play Console. */
	public record Play(String packageName, String serviceAccountJson, Duration maxTokenAge, String apiUrl,
			String tokenUrl) {

		public boolean configured() {
			return serviceAccountJson != null && !serviceAccountJson.isBlank();
		}
	}

	/** Apple App Attest: {@code appId} is {@code <team id>.<bundle id>}; {@code rootCa} overrides Apple's root (tests). */
	public record Apple(String appId, boolean allowDevelopment, String rootCa) {

		public boolean configured() {
			return appId != null && !appId.isBlank();
		}
	}

	/** Cloudflare Turnstile, the only check available to web clients. */
	public record Turnstile(String siteKey, String secret, String verifyUrl) {

		public boolean configured() {
			return secret != null && !secret.isBlank();
		}
	}

	public record Staff(Duration tokenTtl, Duration setupTtl, int maxFailedLogins, Duration lockout,
			String bootstrapAdminEmail) {
	}

	/** {@code autoHideFlags}: open flags from distinct accounts that hide a report until reviewed (0 = never). */
	public record Moderation(int autoHideFlags) {
	}

	/**
	 * Visibility threshold of a taxi's information (plan §9.12): published reports, and distinct reporting
	 * devices among them. Below it a lookup answers exactly as for a taxi nobody reported.
	 * {@code rankingCache}: how long the order of the best / worst ranking is reused.
	 */
	public record Taxis(int minReports, int minDistinctDevices, Duration rankingCache, Badge badge) {

		/**
		 * The "liked by passengers" badge (Phase 11), over the reports of the last {@code window}: at least
		 * {@code minPraise} praise reports from {@code minDevices} devices, a reliability-weighted positive share of
		 * {@code minShare}, and no published problem of severity {@code cancelSeverity} or more.
		 */
		public record Badge(int minPraise, int minDevices, double minShare, int cancelSeverity, Duration window) {
		}
	}

	/**
	 * {@code closedReports}: how long WITHDRAWN and REMOVED reports are kept after that decision.
	 * {@code reportIdentifiers}: age after which a report loses its install hash and free text (counts stay).
	 */
	public record Retention(Duration closedReports, Duration reportIdentifiers) {
	}

	/**
	 * The passengers' rights page. {@code published} stays false in production until a lawyer has validated the
	 * text; until then {@code GET /rights} answers 404 there.
	 */
	public record Rights(boolean published) {
	}

	/**
	 * Evidence attached to reports (Phase 14). {@code key}: 32 bytes, base64, wrapping the per-file keys.
	 * {@code uploadWindow}: how long after sending its report an app may still attach files.
	 * {@code store}: LOCAL (a directory, development) or S3 (any S3-compatible host, production).
	 * {@code requireReview}: a moderator accepts each file before verified profiles see it (production); off, files
	 * are accepted on arrival (development).
	 */
	public record Evidence(String key, Duration uploadWindow, int maxFiles, DataSize maxPhoto, DataSize maxDocument,
			DataSize maxVideo, Duration maxVideoDuration, Store store, String localDir, S3 s3, boolean requireReview) {

		public enum Store {
			LOCAL, S3
		}

		/** {@code pathStyle}: most self-hosted stores (Garage, MinIO, SeaweedFS) need path-style URLs. */
		public record S3(String endpoint, String region, String bucket, String accessKey, String secretKey,
				boolean pathStyle) {
		}
	}
}
