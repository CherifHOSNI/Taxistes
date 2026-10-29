package tn.taxistes.security;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

import tn.taxistes.common.TaxistesProperties;

/**
 * Single EC P-256 signing key for the tokens we issue to anonymous device identities.
 * Loaded from {@code taxistes.security.jwt.jwk}; falls back to an ephemeral key so a
 * developer checkout runs with zero configuration.
 */
@Configuration
class JwtKeyConfig {

	private static final Logger log = LoggerFactory.getLogger(JwtKeyConfig.class);

	@Bean
	ECKey jwtSigningKey(TaxistesProperties props) throws ParseException, JOSEException {
		String jwk = props.security().jwt().jwk();
		if (jwk != null && !jwk.isBlank()) {
			return ECKey.parse(jwk);
		}
		log.warn("No taxistes.security.jwt.jwk configured — generating an EPHEMERAL signing key. "
				+ "Tokens will not survive a restart. Never run production like this.");
		return generate();
	}

	static ECKey generate() throws JOSEException {
		return new ECKeyGenerator(Curve.P_256)
				.keyUse(KeyUse.SIGNATURE)
				.algorithm(JWSAlgorithm.ES256)
				.keyID(UUID.randomUUID().toString())
				.generate();
	}

	/** Signature + expiry, plus every {@code OAuth2TokenValidator<Jwt>} bean (issuer, device still active). */
	@Bean
	JwtDecoder jwtDecoder(ECKey key, List<OAuth2TokenValidator<Jwt>> extraValidators) {
		JWKSource<SecurityContext> publicKeys = new ImmutableJWKSet<>(new JWKSet(key.toPublicJWK()));
		DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
		processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.ES256, publicKeys));
		NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
		List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
		validators.add(JwtValidators.createDefault());
		validators.addAll(extraValidators);
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
		return decoder;
	}

	@Bean
	JwtEncoder jwtEncoder(ECKey key) {
		return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
	}
}
