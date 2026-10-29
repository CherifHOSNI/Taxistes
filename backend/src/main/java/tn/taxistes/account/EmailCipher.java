package tn.taxistes.account;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.security.Hashing;

/**
 * Optional recovery e-mail at rest: AES-256-GCM ciphertext bound to the owning user id (AAD),
 * plus a peppered hash for lookup. The key is separate from the pepper.
 */
@Component
class EmailCipher {

	private static final int IV_LENGTH = 12;
	private static final int TAG_BITS = 128;

	private final SecretKey key;
	private final Hashing hashing;
	private final SecureRandom random = new SecureRandom();

	EmailCipher(TaxistesProperties props, Hashing hashing) {
		this.hashing = hashing;
		String configured = props.security().emailKey();
		if (configured != null && !configured.isBlank()) {
			byte[] raw = Base64.getDecoder().decode(configured.strip());
			if (raw.length != 32) {
				throw new IllegalStateException("taxistes.security.email-key must be 32 bytes, base64-encoded");
			}
			this.key = new SecretKeySpec(raw, "AES");
		}
		else {
			LoggerFactory.getLogger(EmailCipher.class).warn("No taxistes.security.email-key configured — deriving "
					+ "the e-mail key from the pepper. Set TAXISTES_EMAIL_KEY in production.");
			this.key = new SecretKeySpec(derive(props.security().pepper()), "AES");
		}
	}

	static String normalize(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	/** Lookup hash of an already normalised address. */
	String hash(String normalizedEmail) {
		return hashing.stable("email:" + normalizedEmail);
	}

	byte[] encrypt(String normalizedEmail, UUID owner) {
		try {
			byte[] iv = new byte[IV_LENGTH];
			random.nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
			cipher.updateAAD(aad(owner));
			byte[] ct = cipher.doFinal(normalizedEmail.getBytes(StandardCharsets.UTF_8));
			return ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	String decrypt(byte[] blob, UUID owner) {
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, blob, 0, IV_LENGTH));
			cipher.updateAAD(aad(owner));
			return new String(cipher.doFinal(blob, IV_LENGTH, blob.length - IV_LENGTH), StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("Cannot decrypt recovery e-mail (wrong key?)", e);
		}
	}

	/** {@code c***@gmail.com} — enough for the owner to recognise it, nothing more. */
	static String mask(String email) {
		int at = email.indexOf('@');
		if (at <= 0) {
			return "***";
		}
		return email.charAt(0) + "***" + email.substring(at);
	}

	private static byte[] aad(UUID owner) {
		return owner.toString().getBytes(StandardCharsets.US_ASCII);
	}

	private static byte[] derive(String pepper) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return mac.doFinal("taxistes-email-key-v1".getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
