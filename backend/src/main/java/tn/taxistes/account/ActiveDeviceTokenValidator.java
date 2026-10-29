package tn.taxistes.account;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Rejects access tokens whose device was revoked or whose account was deleted, so logout of a
 * lost phone and {@code DELETE /me} take effect immediately instead of after the token expires.
 * One primary-key lookup per authenticated request.
 */
@Component
class ActiveDeviceTokenValidator implements OAuth2TokenValidator<Jwt> {

	private static final OAuth2TokenValidatorResult REJECTED = OAuth2TokenValidatorResult.failure(
			new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "Device revoked or account deleted", null));

	private final JdbcClient jdbc;

	ActiveDeviceTokenValidator(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		if (!TokenService.ISSUER.equals(jwt.getClaimAsString("iss"))) {
			return REJECTED;
		}
		UUID userId;
		UUID deviceId;
		try {
			userId = UUID.fromString(jwt.getSubject());
			deviceId = UUID.fromString(jwt.getClaimAsString(TokenService.DEVICE_CLAIM));
		}
		catch (IllegalArgumentException | NullPointerException e) {
			return REJECTED;
		}
		boolean active = jdbc.sql("""
				SELECT count(*) FROM device_credential d
				JOIN app_user u ON u.id = d.user_id
				WHERE d.id = :device AND d.user_id = :user AND d.revoked_at IS NULL AND u.status = 'ACTIVE'
				""")
				.param("device", deviceId)
				.param("user", userId)
				.query(Long.class)
				.single() > 0;
		return active ? OAuth2TokenValidatorResult.success() : REJECTED;
	}
}
