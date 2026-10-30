package tn.taxistes.account;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Random secrets handed to clients (challenges, refresh tokens, recovery codes). All carry at
 * least 100 bits of entropy, so a fast hash is enough to store them.
 */
public final class Secrets {

	/** Crockford base32: no I, L, O or U, so a code copied by hand survives. */
	private static final char[] CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
	private static final int RECOVERY_GROUPS = 4;
	private static final int RECOVERY_GROUP_LENGTH = 5;

	private static final SecureRandom RANDOM = new SecureRandom();

	private Secrets() {
	}

	/** 256-bit url-safe token. */
	public static String token() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** {@code XXXXX-XXXXX-XXXXX-XXXXX}: 20 base32 characters = 100 bits, shown once at sign-up. */
	static String recoveryCode() {
		StringBuilder code = new StringBuilder();
		for (int g = 0; g < RECOVERY_GROUPS; g++) {
			if (g > 0) {
				code.append('-');
			}
			for (int i = 0; i < RECOVERY_GROUP_LENGTH; i++) {
				code.append(CROCKFORD[RANDOM.nextInt(CROCKFORD.length)]);
			}
		}
		return code.toString();
	}

	/** Canonical form of a typed recovery code: case, separators and look-alike letters ignored. */
	static String normalizeRecoveryCode(String typed) {
		if (typed == null) {
			return "";
		}
		StringBuilder out = new StringBuilder();
		for (char c : typed.toUpperCase(Locale.ROOT).toCharArray()) {
			switch (c) {
				case 'O' -> out.append('0');
				case 'I', 'L' -> out.append('1');
				case '-', ' ', '\t' -> {
				}
				default -> out.append(c);
			}
		}
		return out.toString();
	}

	/** 8-digit one-time code sent by e-mail; short-lived and limited to a few attempts. */
	static String emailCode() {
		return String.format("%08d", RANDOM.nextInt(100_000_000));
	}

	public static String sha256(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
