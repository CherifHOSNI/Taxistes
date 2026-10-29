package tn.taxistes.account;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.text.ParseException;
import java.util.Base64;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;

import tn.taxistes.common.ApiException;

/**
 * Device public keys (EC P-256 JWK) and proof of possession. A client proves it holds the
 * private key by signing {@code "taxistes-auth-v1:" + challenge} with ECDSA/SHA-256.
 *
 * <p>The signature is base64url, in either encoding platforms produce natively: raw
 * {@code r||s} (64 bytes — WebCrypto, CryptoKit {@code rawRepresentation}) or ASN.1 DER
 * (Android Keystore, CryptoKit {@code derRepresentation}).
 */
final class DeviceKeys {

	static final String SIGNED_PREFIX = "taxistes-auth-v1:";
	private static final int RAW_SIGNATURE_LENGTH = 64;

	/** A validated public key with its RFC 7638 thumbprint. */
	record PublicKey(String jwkJson, String thumbprint, ECPublicKey key) {
	}

	private DeviceKeys() {
	}

	/** Parses a client-supplied JWK; refuses anything that is not a bare P-256 public key. */
	static PublicKey parse(String jwkJson) {
		try {
			ECKey jwk = ECKey.parse(jwkJson);
			if (!Curve.P_256.equals(jwk.getCurve()) || jwk.isPrivate()) {
				throw ApiException.badRequest("auth.key.invalid");
			}
			ECKey publicOnly = jwk.toPublicJWK();
			return new PublicKey(publicOnly.toJSONString(), publicOnly.computeThumbprint().toString(),
					publicOnly.toECPublicKey());
		}
		catch (ParseException | JOSEException | IllegalArgumentException e) {
			throw ApiException.badRequest("auth.key.invalid");
		}
	}

	static boolean verify(ECPublicKey key, String challenge, String signatureB64Url) {
		byte[] signature;
		try {
			signature = Base64.getUrlDecoder().decode(stripPadding(signatureB64Url));
		}
		catch (IllegalArgumentException e) {
			return false;
		}
		String algorithm = signature.length == RAW_SIGNATURE_LENGTH ? "SHA256withECDSAinP1363Format" : "SHA256withECDSA";
		try {
			Signature verifier = Signature.getInstance(algorithm);
			verifier.initVerify(key);
			verifier.update((SIGNED_PREFIX + challenge).getBytes(StandardCharsets.UTF_8));
			return verifier.verify(signature);
		}
		catch (GeneralSecurityException e) {
			return false; // malformed DER and friends are simply invalid signatures
		}
	}

	private static String stripPadding(String s) {
		return s.strip().replace("=", "");
	}
}
