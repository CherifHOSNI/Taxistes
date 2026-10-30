package tn.taxistes.moderation;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import tn.taxistes.common.TaxistesProperties;

/**
 * TOTP secrets at rest: AES-256-GCM bound to the staff id. The key is derived from the e-mail key (or
 * the pepper in development) with its own label, so a database dump alone yields no second factor.
 */
@Component
class TotpSecretCipher {

	private static final int IV_LENGTH = 12;
	private static final int TAG_BITS = 128;

	private final SecretKey key;
	private final SecureRandom random = new SecureRandom();

	TotpSecretCipher(TaxistesProperties props) {
		String emailKey = props.security().emailKey();
		byte[] master = emailKey != null && !emailKey.isBlank() ? Base64.getDecoder().decode(emailKey.strip())
				: props.security().pepper().getBytes(StandardCharsets.UTF_8);
		this.key = new SecretKeySpec(hmac(master, "taxistes-totp-key-v1"), "AES");
	}

	byte[] encrypt(byte[] secret, UUID staffId) {
		try {
			byte[] iv = new byte[IV_LENGTH];
			random.nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
			cipher.updateAAD(staffId.toString().getBytes(StandardCharsets.US_ASCII));
			byte[] ct = cipher.doFinal(secret);
			return ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	byte[] decrypt(byte[] blob, UUID staffId) {
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, blob, 0, IV_LENGTH));
			cipher.updateAAD(staffId.toString().getBytes(StandardCharsets.US_ASCII));
			return cipher.doFinal(blob, IV_LENGTH, blob.length - IV_LENGTH);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("Cannot decrypt a TOTP secret (wrong key?)", e);
		}
	}

	private static byte[] hmac(byte[] key, String label) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(key, "HmacSHA256"));
			return mac.doFinal(label.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
