package tn.taxistes.support;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;

/** What a phone does with its Secure Enclave / Keystore key, in plain JCA for tests. */
public final class TestDeviceKey {

	private static final String PREFIX = "taxistes-auth-v1:";

	private final KeyPair pair;

	public TestDeviceKey() {
		try {
			KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
			gen.initialize(new ECGenParameterSpec("secp256r1"));
			this.pair = gen.generateKeyPair();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	public String publicJwk() {
		return new ECKey.Builder(Curve.P_256, (ECPublicKey) pair.getPublic()).build().toJSONString();
	}

	/** Raw r||s, as WebCrypto and CryptoKit produce. */
	public String signRaw(String challenge) {
		return sign("SHA256withECDSAinP1363Format", challenge);
	}

	/** ASN.1 DER, as the Android Keystore produces. */
	public String signDer(String challenge) {
		return sign("SHA256withECDSA", challenge);
	}

	private String sign(String algorithm, String challenge) {
		try {
			Signature signer = Signature.getInstance(algorithm);
			signer.initSign(pair.getPrivate());
			signer.update((PREFIX + challenge).getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
