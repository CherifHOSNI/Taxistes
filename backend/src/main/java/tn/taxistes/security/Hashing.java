package tn.taxistes.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tn.taxistes.common.TaxistesProperties;

/**
 * Keyed hashing for the few identifiers we must correlate (install id, client IP) without
 * ever storing them. The pepper lives only in server configuration, so a database dump
 * alone cannot be reversed to a device or an address.
 */
@Component
public class Hashing {

	private static final String HMAC = "HmacSHA256";

	private final byte[] pepper;

	public Hashing(TaxistesProperties props) {
		this.pepper = props.security().pepper().getBytes(StandardCharsets.UTF_8);
		if (props.security().usesDefaultPepper()) {
			LoggerFactory.getLogger(Hashing.class)
					.warn("taxistes.security.pepper is the development default — set TAXISTES_PEPPER in production.");
		}
	}

	/** Stable hash (survives restarts) — used for the per-install column on reports. */
	public String stable(String value) {
		return hex(hmac(pepper, value));
	}

	/**
	 * Hash whose key rotates daily — used for IP rate-limit buckets so even the in-memory
	 * key cannot be linked across days.
	 */
	public String daily(String value) {
		byte[] dailyKey = hmac(pepper, "day:" + LocalDate.now(ZoneOffset.UTC));
		return hex(hmac(dailyKey, value));
	}

	private static byte[] hmac(byte[] key, String value) {
		try {
			Mac mac = Mac.getInstance(HMAC);
			mac.init(new SecretKeySpec(key, HMAC));
			return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String hex(byte[] bytes) {
		return HexFormat.of().formatHex(bytes);
	}
}
