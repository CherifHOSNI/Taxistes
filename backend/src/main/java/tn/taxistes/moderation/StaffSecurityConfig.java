package tn.taxistes.moderation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

/**
 * Its own filter chain for {@code /api/v1/admin/**}: only staff tokens (audience {@code taxistes-staff})
 * are accepted there, and staff tokens are refused everywhere else (they carry no device claim). The
 * decoder is deliberately not a bean, so the citizen chain keeps its own.
 */
@Configuration
class StaffSecurityConfig {

	private static final OAuth2TokenValidatorResult REVOKED = OAuth2TokenValidatorResult.failure(
			new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "Staff account disabled or signed out", null));

	@Bean
	@Order(1)
	SecurityFilterChain staffSecurity(HttpSecurity http, ECKey jwtSigningKey, JdbcClient jdbc) throws Exception {
		http
			.securityMatcher("/api/v1/admin/**")
			.csrf(csrf -> csrf.disable())
			.cors(Customizer.withDefaults())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(auth -> auth
				.requestMatchers(HttpMethod.POST, "/api/v1/admin/auth/login", "/api/v1/admin/auth/setup/**").permitAll()
				.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
				.requestMatchers("/api/v1/admin/staff", "/api/v1/admin/staff/**", "/api/v1/admin/evidence/access-log")
					.hasRole(StaffRole.ADMIN.name())
				.requestMatchers(HttpMethod.POST, "/api/v1/admin/evidence/*/accept", "/api/v1/admin/evidence/*/reject")
					.hasRole(StaffRole.MODERATOR.name())
				// verified profiles: their own session and the evidence, nothing of the moderation queue
				.requestMatchers("/api/v1/admin/me", "/api/v1/admin/auth/logout", "/api/v1/admin/evidence/**")
					.hasRole(StaffRole.VERIFIED.name())
				.anyRequest().hasRole(StaffRole.MODERATOR.name()))
			.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt
				.decoder(decoder(jwtSigningKey, jdbc))
				.jwtAuthenticationConverter(roles())));
		return http.build();
	}

	private static NimbusJwtDecoder decoder(ECKey key, JdbcClient jdbc) {
		DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
		processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.ES256,
				new ImmutableJWKSet<>(new JWKSet(key.toPublicJWK()))));
		NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
		List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
		validators.add(JwtValidators.createDefaultWithIssuer("taxistes"));
		validators.add(new JwtClaimValidator<List<String>>("aud",
				aud -> aud != null && aud.contains(StaffAuthService.AUDIENCE)));
		validators.add(jwt -> stillValid(jwt, jdbc) ? OAuth2TokenValidatorResult.success() : REVOKED);
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
		return decoder;
	}

	/** Disabling, resetting or signing out bumps {@code token_version}: one primary-key lookup per request. */
	private static boolean stillValid(Jwt jwt, JdbcClient jdbc) {
		UUID id;
		Number version;
		try {
			id = UUID.fromString(jwt.getSubject());
			version = jwt.getClaim(StaffAuthService.VERSION_CLAIM);
		}
		catch (IllegalArgumentException | NullPointerException | ClassCastException e) {
			return false;
		}
		if (version == null) {
			return false;
		}
		return jdbc.sql("""
				SELECT count(*) FROM staff_account
				WHERE id = :id AND disabled_at IS NULL AND token_version = :version AND role = :role
				""")
				.param("id", id)
				.param("version", version.intValue())
				.param("role", String.valueOf(jwt.getClaimAsString(StaffAuthService.ROLE_CLAIM)))
				.query(Long.class)
				.single() > 0;
	}

	/** ADMIN implies MODERATOR, which implies VERIFIED. */
	private static JwtAuthenticationConverter roles() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(jwt -> {
			List<GrantedAuthority> authorities = new ArrayList<>();
			StaffRole role;
			try {
				role = StaffRole.valueOf(String.valueOf(jwt.getClaimAsString(StaffAuthService.ROLE_CLAIM)));
			}
			catch (IllegalArgumentException e) {
				return authorities;
			}
			for (StaffRole r : StaffRole.values()) {
				if (r.ordinal() <= role.ordinal()) {
					authorities.add(new SimpleGrantedAuthority("ROLE_" + r.name()));
				}
			}
			return authorities;
		});
		return converter;
	}
}
