package tn.taxistes.account;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;

/**
 * Short-lived ES256 access tokens plus rotating refresh tokens. Presenting a refresh token
 * that was already rotated means it leaked, so every token of that device is revoked.
 */
@Service
class TokenService {

	static final String ISSUER = "taxistes";
	/** Claim carrying the device credential id, checked on every request. */
	static final String DEVICE_CLAIM = "did";

	record Tokens(String accessToken, Instant accessTokenExpiresAt, String refreshToken,
			Instant refreshTokenExpiresAt) {
	}

	private final JwtEncoder encoder;
	private final RefreshTokenRepository refreshTokens;
	private final TaxistesProperties props;

	TokenService(JwtEncoder encoder, RefreshTokenRepository refreshTokens, TaxistesProperties props) {
		this.encoder = encoder;
		this.refreshTokens = refreshTokens;
		this.props = props;
	}

	@Transactional
	Tokens issue(UUID userId, UUID deviceId) {
		Instant now = Instant.now();
		String refresh = Secrets.token();
		RefreshToken stored = new RefreshToken(userId, deviceId, Secrets.sha256(refresh),
				now.plus(props.auth().refreshTokenTtl()));
		refreshTokens.save(stored);
		return tokens(userId, deviceId, now, refresh, stored);
	}

	/** Exchanges a refresh token for a new pair; the presented token becomes unusable. */
	@Transactional(noRollbackFor = ApiException.class)
	Tokens rotate(String presented) {
		Instant now = Instant.now();
		RefreshToken current = find(presented);
		if (!current.isUsable(now)) {
			if (current.wasRotated()) {
				refreshTokens.revokeAllForDevice(current.getDeviceId(), now);
			}
			throw invalid();
		}
		String refresh = Secrets.token();
		RefreshToken next = new RefreshToken(current.getUserId(), current.getDeviceId(), Secrets.sha256(refresh),
				now.plus(props.auth().refreshTokenTtl()));
		refreshTokens.save(next);
		current.rotateTo(next.getId(), now);
		return tokens(current.getUserId(), current.getDeviceId(), now, refresh, next);
	}

	@Transactional
	void revoke(String presented) {
		refreshTokens.findByTokenHash(Secrets.sha256(nullToEmpty(presented)))
				.ifPresent(t -> t.revoke(Instant.now()));
	}

	private RefreshToken find(String presented) {
		return refreshTokens.findByTokenHash(Secrets.sha256(nullToEmpty(presented))).orElseThrow(TokenService::invalid);
	}

	private Tokens tokens(UUID userId, UUID deviceId, Instant now, String refresh, RefreshToken stored) {
		Instant accessExpires = now.plus(props.auth().accessTokenTtl());
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(ISSUER)
				.subject(userId.toString())
				.claim(DEVICE_CLAIM, deviceId.toString())
				.issuedAt(now)
				.expiresAt(accessExpires)
				.build();
		String access = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.ES256).build(), claims))
				.getTokenValue();
		return new Tokens(access, accessExpires, refresh, stored.getExpiresAt());
	}

	private static ApiException invalid() {
		return new ApiException(HttpStatus.UNAUTHORIZED, "auth.refresh.invalid");
	}

	private static String nullToEmpty(String s) {
		return s == null ? "" : s;
	}
}
