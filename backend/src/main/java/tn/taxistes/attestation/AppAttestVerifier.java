package tn.taxistes.attestation;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.cbor.CBORMapper;

/**
 * Apple App Attest, following Apple's "Validating apps that connect to your server". The iOS app attests
 * its key on its first write and sends an assertion on every later one, each over the SHA-256 of the
 * body ({@code clientDataHash}).
 * <ul>
 * <li>Attestation: the certificate chain ends at Apple's App Attestation root, the leaf certifies the
 * nonce {@code SHA-256(authData || clientDataHash)} and the key, and {@code authData} names our app. The
 * public key is then stored with a counter of 0. A key id seen before is a replay.</li>
 * <li>Assertion: the stored key signed {@code SHA-256(authenticatorData || clientDataHash)} for our app,
 * and the counter went up (atomically, so a replayed assertion loses the race).</li>
 * </ul>
 */
@Component
class AppAttestVerifier {

	static final String NONCE_EXTENSION_OID = "1.2.840.113635.100.8.2";
	static final byte[] AAGUID_PRODUCTION = "appattest\0\0\0\0\0\0\0".getBytes(StandardCharsets.US_ASCII);
	static final byte[] AAGUID_DEVELOPMENT = "appattestdevelop".getBytes(StandardCharsets.US_ASCII);
	private static final String APPLE_ROOT = "attestation/apple-app-attestation-root-ca.pem";

	private final TaxistesProperties.Apple config;
	private final JdbcClient jdbc;
	private final CBORMapper cbor = new CBORMapper();
	private final TrustAnchor root;
	private final byte[] rpIdHash;

	AppAttestVerifier(TaxistesProperties props, JdbcClient jdbc) throws IOException, GeneralSecurityException {
		this.config = props.attestation().apple();
		this.jdbc = jdbc;
		this.root = new TrustAnchor(loadRoot(config.rootCa()), null);
		this.rpIdHash = config.configured() ? sha256(config.appId().getBytes(StandardCharsets.UTF_8)) : null;
	}

	boolean enabled() {
		return config.configured();
	}

	void attest(String keyId, String attestationBase64, byte[] clientDataHash) {
		byte[] keyIdBytes = base64(keyId);
		JsonNode attestation = cbor(attestationBase64);
		if (!"apple-appattest".equals(attestation.path("fmt").asString(""))) {
			throw AttestationFailure.of("App Attest: unexpected format");
		}
		byte[] authData = binary(attestation.path("authData"));
		List<X509Certificate> chain = chain(attestation.path("attStmt").path("x5c"));
		X509Certificate leaf = chain.getFirst();

		byte[] nonce = sha256(concat(authData, clientDataHash));
		if (!Arrays.equals(nonce, certifiedNonce(leaf))) {
			throw AttestationFailure.of("App Attest: nonce mismatch");
		}
		if (!Arrays.equals(keyIdBytes, sha256(uncompressedPoint((ECPublicKey) leaf.getPublicKey())))) {
			throw AttestationFailure.of("App Attest: key id does not match the certified key");
		}
		AuthenticatorData data = AuthenticatorData.parse(authData, true);
		checkRelyingParty(data);
		if (data.counter() != 0) {
			throw AttestationFailure.of("App Attest: attestation counter is not 0");
		}
		String environment;
		if (Arrays.equals(data.aaguid(), AAGUID_PRODUCTION)) {
			environment = "production";
		}
		else if (Arrays.equals(data.aaguid(), AAGUID_DEVELOPMENT) && config.allowDevelopment()) {
			environment = "development";
		}
		else {
			throw AttestationFailure.of("App Attest: environment not accepted");
		}
		if (!Arrays.equals(data.credentialId(), keyIdBytes)) {
			throw AttestationFailure.of("App Attest: credential id does not match the key id");
		}
		int inserted = jdbc.sql("""
				INSERT INTO app_attest_key (key_id, public_key, sign_count, environment)
				VALUES (:key, :publicKey, 0, :env) ON CONFLICT (key_id) DO NOTHING
				""")
				.param("key", keyId)
				.param("publicKey", leaf.getPublicKey().getEncoded())
				.param("env", environment)
				.update();
		if (inserted == 0) {
			throw AttestationFailure.of("App Attest: key already attested (replay)");
		}
	}

	void assertion(String keyId, String assertionBase64, byte[] clientDataHash) {
		Optional<StoredKey> stored = jdbc.sql("SELECT public_key, sign_count FROM app_attest_key WHERE key_id = :key")
				.param("key", keyId)
				.query((rs, n) -> new StoredKey(rs.getBytes(1), rs.getLong(2)))
				.optional();
		if (stored.isEmpty()) {
			// the app forgets its key on this code and attests a new one on the next write
			throw ApiException.forbidden("attestation.unknownKey");
		}
		JsonNode assertion = cbor(assertionBase64);
		byte[] authData = binary(assertion.path("authenticatorData"));
		byte[] signature = binary(assertion.path("signature"));
		byte[] nonce = sha256(concat(authData, clientDataHash));
		try {
			PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(stored.get().publicKey()));
			Signature verifier = Signature.getInstance("SHA256withECDSA");
			verifier.initVerify(key);
			verifier.update(nonce);
			if (!verifier.verify(signature)) {
				throw AttestationFailure.of("App Attest: bad assertion signature");
			}
		}
		catch (GeneralSecurityException e) {
			throw AttestationFailure.of("App Attest: unreadable assertion signature");
		}
		AuthenticatorData data = AuthenticatorData.parse(authData, false);
		checkRelyingParty(data);
		int updated = jdbc.sql("""
				UPDATE app_attest_key SET sign_count = :counter, last_used_at = now()
				WHERE key_id = :key AND sign_count < :counter
				""")
				.param("counter", data.counter())
				.param("key", keyId)
				.update();
		if (updated == 0) {
			throw AttestationFailure.of("App Attest: counter did not increase (replay)");
		}
	}

	private void checkRelyingParty(AuthenticatorData data) {
		if (!Arrays.equals(data.rpIdHash(), rpIdHash)) {
			throw AttestationFailure.of("App Attest: another app id");
		}
	}

	private List<X509Certificate> chain(JsonNode x5c) {
		try {
			CertificateFactory factory = CertificateFactory.getInstance("X.509");
			List<X509Certificate> certs = new ArrayList<>();
			for (JsonNode der : x5c.values()) {
				certs.add((X509Certificate) factory.generateCertificate(new ByteArrayInputStream(binary(der))));
			}
			if (certs.isEmpty()) {
				throw AttestationFailure.of("App Attest: empty certificate chain");
			}
			PKIXParameters params = new PKIXParameters(Set.of(root));
			params.setRevocationEnabled(false);
			CertPathValidator.getInstance("PKIX").validate(factory.generateCertPath(certs), params);
			return certs;
		}
		catch (GeneralSecurityException e) {
			throw AttestationFailure.of("App Attest: certificate chain rejected (" + e.getMessage() + ")");
		}
	}

	/** The extension holds {@code SEQUENCE { [1] EXPLICIT OCTET STRING nonce }}, itself in an OCTET STRING. */
	static byte[] certifiedNonce(X509Certificate leaf) {
		byte[] ext = leaf.getExtensionValue(NONCE_EXTENSION_OID);
		if (ext == null) {
			throw AttestationFailure.of("App Attest: leaf certificate without nonce");
		}
		try {
			ByteBuffer der = Der.content(ByteBuffer.wrap(ext), 0x04);
			der = Der.content(der, 0x30);
			der = Der.content(der, 0xA1);
			der = Der.content(der, 0x04);
			byte[] nonce = new byte[der.remaining()];
			der.get(nonce);
			return nonce;
		}
		catch (RuntimeException e) {
			throw AttestationFailure.of("App Attest: unreadable nonce extension");
		}
	}

	static byte[] uncompressedPoint(ECPublicKey key) {
		ByteBuffer out = ByteBuffer.allocate(65).put((byte) 0x04);
		out.put(fixed32(key.getW().getAffineX())).put(fixed32(key.getW().getAffineY()));
		return out.array();
	}

	private static byte[] fixed32(BigInteger n) {
		byte[] raw = n.toByteArray();
		byte[] out = new byte[32];
		int copy = Math.min(raw.length, 32);
		System.arraycopy(raw, raw.length - copy, out, 32 - copy, copy);
		return out;
	}

	private JsonNode cbor(String base64) {
		try {
			return cbor.readTree(base64(base64));
		}
		catch (JacksonException e) {
			throw AttestationFailure.of("App Attest: unreadable CBOR");
		}
	}

	private static byte[] binary(JsonNode node) {
		if (!node.isBinary()) {
			throw AttestationFailure.of("App Attest: missing binary field");
		}
		return node.binaryValue();
	}

	private static byte[] base64(String value) {
		try {
			return Base64.getDecoder().decode(value);
		}
		catch (IllegalArgumentException e) {
			throw AttestationFailure.of("App Attest: not base64");
		}
	}

	private static X509Certificate loadRoot(String configuredPem) throws IOException, GeneralSecurityException {
		CertificateFactory factory = CertificateFactory.getInstance("X.509");
		if (configuredPem != null && !configuredPem.isBlank()) {
			return (X509Certificate) factory.generateCertificate(
					new ByteArrayInputStream(configuredPem.getBytes(StandardCharsets.US_ASCII)));
		}
		try (InputStream in = new ClassPathResource(APPLE_ROOT).getInputStream()) {
			return (X509Certificate) factory.generateCertificate(in);
		}
	}

	static byte[] sha256(byte[] bytes) {
		return AttestationService.sha256(bytes);
	}

	private static byte[] concat(byte[] a, byte[] b) {
		return ByteBuffer.allocate(a.length + b.length).put(a).put(b).array();
	}

	private record StoredKey(byte[] publicKey, long counter) {
	}

	/** WebAuthn authenticator data: rpIdHash(32) flags(1) counter(4) [aaguid(16) credIdLen(2) credId …]. */
	record AuthenticatorData(byte[] rpIdHash, long counter, byte[] aaguid, byte[] credentialId) {

		static AuthenticatorData parse(byte[] raw, boolean withCredential) {
			try {
				ByteBuffer in = ByteBuffer.wrap(raw);
				byte[] rpIdHash = new byte[32];
				in.get(rpIdHash);
				in.get(); // flags
				long counter = Integer.toUnsignedLong(in.getInt());
				if (!withCredential) {
					return new AuthenticatorData(rpIdHash, counter, null, null);
				}
				byte[] aaguid = new byte[16];
				in.get(aaguid);
				byte[] credentialId = new byte[Short.toUnsignedInt(in.getShort())];
				in.get(credentialId);
				return new AuthenticatorData(rpIdHash, counter, aaguid, credentialId);
			}
			catch (RuntimeException e) {
				throw AttestationFailure.of("App Attest: truncated authenticator data");
			}
		}
	}

	/** Just enough DER to unwrap the nonce extension: definite lengths, single-byte tags. */
	static final class Der {

		private Der() {
		}

		static ByteBuffer content(ByteBuffer in, int expectedTag) {
			int tag = in.get() & 0xFF;
			if (tag != expectedTag) {
				throw new IllegalArgumentException("DER tag " + tag);
			}
			int length = in.get() & 0xFF;
			if (length > 0x80) {
				int bytes = length & 0x7F;
				length = 0;
				for (int i = 0; i < bytes; i++) {
					length = (length << 8) | (in.get() & 0xFF);
				}
			}
			ByteBuffer content = in.slice(in.position(), length);
			in.position(in.position() + length);
			return content;
		}
	}
}
