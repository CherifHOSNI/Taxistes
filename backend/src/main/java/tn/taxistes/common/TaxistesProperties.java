package tn.taxistes.common;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** All application-specific settings (bound from the {@code taxistes.*} prefix). */
@ConfigurationProperties(prefix = "taxistes")
public record TaxistesProperties(Security security, Reports reports, Auth auth) {

	public record Security(String pepper, boolean trustProxy, List<String> corsAllowedOrigins, Jwt jwt,
			String emailKey) {

		public static final String DEFAULT_PEPPER = "dev-pepper-change-me";

		public boolean usesDefaultPepper() {
			return DEFAULT_PEPPER.equals(pepper);
		}
	}

	public record Jwt(String jwk) {
	}

	public record Reports(boolean autoPublish, int maxPerHourPerIp, int maxPerHourPerInstall) {
	}

	public record Auth(Duration accessTokenTtl, Duration refreshTokenTtl, Duration challengeTtl,
			Duration emailCodeTtl, int maxPerHourPerIp, String mailFrom) {
	}
}
