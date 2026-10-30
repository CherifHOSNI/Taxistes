package tn.taxistes.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class TotpTest {

	/** RFC 6238 appendix B, SHA-1 secret; the 8-digit vectors truncated to the 6 digits apps show. */
	static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

	@Test
	void matchesTheRfcVectors() {
		assertThat(Totp.code(RFC_SECRET, Totp.step(Instant.ofEpochSecond(59)))).isEqualTo("287082");
		assertThat(Totp.code(RFC_SECRET, Totp.step(Instant.ofEpochSecond(1111111109)))).isEqualTo("081804");
		assertThat(Totp.code(RFC_SECRET, Totp.step(Instant.ofEpochSecond(1234567890)))).isEqualTo("005924");
	}

	@Test
	void acceptsOnePeriodOfDriftAndNothingMore() {
		Instant now = Instant.ofEpochSecond(1234567890);
		long step = Totp.step(now);
		assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now)).hasValue(step - 1);
		assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step + 1), now)).hasValue(step + 1);
		assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step + 2), now)).isEmpty();
		assertThat(Totp.match(RFC_SECRET, "005 924", now)).hasValue(step);
		assertThat(Totp.match(RFC_SECRET, "abcdef", now)).isEmpty();
		assertThat(Totp.match(RFC_SECRET, null, now)).isEmpty();
	}

	@Test
	void encodesSecretsForAuthenticatorApps() {
		assertThat(Totp.base32(RFC_SECRET)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
		assertThat(Totp.uri("Taxistes", "a b@taxistes.tn", RFC_SECRET))
				.isEqualTo("otpauth://totp/Taxistes%3Aa%20b%40taxistes.tn?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
						+ "&issuer=Taxistes&algorithm=SHA1&digits=6&period=30");
	}
}
