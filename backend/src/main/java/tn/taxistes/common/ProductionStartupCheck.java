package tn.taxistes.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Under the {@code prod} profile, refuses to start on settings that only make sense in development and
 * would otherwise just log a warning: development secrets, an ephemeral JWT key (everyone signed out at each
 * restart), the default database password, browser origins that are not HTTPS, or a proxy whose client
 * addresses are ignored (every visitor would then share one rate-limit bucket), or evidence files kept on the API's
 * own disk or without their key (Phase 14).
 * Attestation settings are checked by {@code AttestationStartupCheck}.
 */
@Component
class ProductionStartupCheck implements InitializingBean {

	static final int MIN_PEPPER_LENGTH = 32;

	private final TaxistesProperties.Security security;
	private final TaxistesProperties.Evidence evidence;
	private final Environment env;

	ProductionStartupCheck(TaxistesProperties props, Environment env) {
		this.security = props.security();
		this.evidence = props.evidence();
		this.env = env;
	}

	@Override
	public void afterPropertiesSet() {
		if (!env.acceptsProfiles(Profiles.of("prod"))) {
			return;
		}
		List<String> problems = problems();
		if (!problems.isEmpty()) {
			throw new IllegalStateException("Refusing to start under the prod profile: " + String.join("; ", problems));
		}
	}

	List<String> problems() {
		List<String> problems = new ArrayList<>();
		if (security.usesDefaultPepper() || blank(security.pepper()) || security.pepper().length() < MIN_PEPPER_LENGTH) {
			problems.add("TAXISTES_PEPPER must be a random secret of at least " + MIN_PEPPER_LENGTH + " characters");
		}
		if (blank(security.jwt().jwk())) {
			problems.add("TAXISTES_JWT_JWK must be set (generate it with JwtKeyGenerator)");
		}
		if (blank(security.emailKey())) {
			problems.add("TAXISTES_EMAIL_KEY must be set (32 random bytes, base64)");
		}
		String dbPassword = env.getProperty("spring.datasource.password");
		if (blank(dbPassword) || "taxistes".equals(dbPassword)) {
			problems.add("DB_PASSWORD must not be the development password");
		}
		if (!security.trustProxy()) {
			problems.add("TAXISTES_TRUST_PROXY must be true: production runs behind the web proxy");
		}
		List<String> origins = security.corsAllowedOrigins() == null ? List.of() : security.corsAllowedOrigins();
		for (String origin : origins) {
			String o = origin.strip().toLowerCase(Locale.ROOT);
			if (!o.startsWith("https://") || o.contains("localhost") || o.contains("127.0.0.1") || o.equals("*")) {
				problems.add("TAXISTES_CORS_ORIGINS may only list https origins of the public site, not " + origin);
			}
		}
		if (blank(evidence.key())) {
			problems.add("TAXISTES_EVIDENCE_KEY must be set (32 random bytes, base64)");
		}
		if (evidence.store() != TaxistesProperties.Evidence.Store.S3) {
			problems.add("TAXISTES_EVIDENCE_STORE must be S3: evidence files are kept on a separate host in production");
		}
		else {
			TaxistesProperties.Evidence.S3 s3 = evidence.s3();
			if (blank(s3.endpoint()) || !s3.endpoint().strip().toLowerCase(Locale.ROOT).startsWith("https://")) {
				problems.add("TAXISTES_EVIDENCE_S3_ENDPOINT must be the https URL of the evidence store");
			}
			if (blank(s3.bucket()) || blank(s3.accessKey()) || blank(s3.secretKey())) {
				problems.add("TAXISTES_EVIDENCE_S3_BUCKET, _ACCESS_KEY and _SECRET_KEY must be set");
			}
		}
		if (env.getProperty("springdoc.swagger-ui.enabled", Boolean.class, true)
				|| env.getProperty("springdoc.api-docs.enabled", Boolean.class, true)) {
			problems.add("Swagger UI and /v3/api-docs must be disabled (application-prod.yml)");
		}
		return problems;
	}

	private static boolean blank(String value) {
		return value == null || value.isBlank();
	}
}
