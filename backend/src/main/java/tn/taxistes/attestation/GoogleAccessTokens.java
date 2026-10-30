package tn.taxistes.attestation;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * OAuth access tokens for a Google service account (the two-legged JWT-bearer flow), so the server
 * needs no Google client library. Tokens are cached until a minute before they expire.
 */
final class GoogleAccessTokens {

	static final String SCOPE = "https://www.googleapis.com/auth/playintegrity";
	private static final Duration ASSERTION_TTL = Duration.ofHours(1);
	private static final Duration EARLY_REFRESH = Duration.ofMinutes(1);

	private final String clientEmail;
	private final String keyId;
	private final RSAPrivateKey privateKey;
	private final String tokenUrl;
	private final RestClient http;
	private final ObjectMapper json;

	private String cached;
	private Instant cachedUntil = Instant.EPOCH;

	GoogleAccessTokens(String serviceAccountJson, String tokenUrl, RestClient http, ObjectMapper json) {
		JsonNode account = json.readTree(serviceAccountJson);
		this.clientEmail = account.path("client_email").asString("");
		this.keyId = account.path("private_key_id").asString("");
		this.privateKey = parsePkcs8(account.path("private_key").asString(""));
		this.tokenUrl = tokenUrl;
		this.http = http;
		this.json = json;
		if (clientEmail.isEmpty()) {
			throw new IllegalStateException("Play Integrity service account JSON has no client_email");
		}
	}

	synchronized String token() {
		Instant now = Instant.now();
		if (cached != null && now.isBefore(cachedUntil)) {
			return cached;
		}
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
		form.add("assertion", assertion(now));
		String body = http.post().uri(tokenUrl).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
				.retrieve().body(String.class);
		JsonNode response = json.readTree(body);
		cached = response.path("access_token").asString("");
		long expiresIn = response.path("expires_in").asLong(0);
		cachedUntil = now.plusSeconds(expiresIn).minus(EARLY_REFRESH);
		return cached;
	}

	private String assertion(Instant now) {
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.issuer(clientEmail)
				.audience(tokenUrl)
				.claim("scope", SCOPE)
				.issueTime(Date.from(now))
				.expirationTime(Date.from(now.plus(ASSERTION_TTL)))
				.build();
		SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(keyId).build(), claims);
		try {
			jwt.sign(new RSASSASigner(privateKey));
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
		return jwt.serialize();
	}

	private static RSAPrivateKey parsePkcs8(String pem) {
		String base64 = pem.replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "").replaceAll("\\s", "");
		try {
			return (RSAPrivateKey) KeyFactory.getInstance("RSA")
					.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
		}
		catch (GeneralSecurityException | IllegalArgumentException e) {
			throw new IllegalStateException("Play Integrity service account JSON has no usable private_key", e);
		}
	}
}
