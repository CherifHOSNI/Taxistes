package tn.taxistes.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import tn.taxistes.common.TaxistesProperties;

class EvidenceCipherTest {

	static TaxistesProperties props(String key) {
		return new TaxistesProperties(new TaxistesProperties.Security("test-pepper", false, List.of(),
				new TaxistesProperties.Jwt(null), null), null, null, null, null, null, null, null, null,
				new TaxistesProperties.Evidence(key, null, 3, null, null, null, null, null, null, null, true));
	}

	final EvidenceCipher cipher = new EvidenceCipher(props(Base64.getEncoder().encodeToString(new byte[32])));
	final UUID id = UUID.randomUUID();

	@ParameterizedTest
	@ValueSource(ints = { 0, 1, EvidenceCipher.CHUNK - 1, EvidenceCipher.CHUNK, EvidenceCipher.CHUNK + 1,
			3 * EvidenceCipher.CHUNK + 17 })
	void roundTripsAnySize(int size) throws IOException {
		byte[] plain = random(size);
		EvidenceCipher.FileKey key = cipher.newFileKey(id);

		byte[] sealed = encrypt(plain, key.raw());

		assertThat(sealed).hasSize((int) EvidenceCipher.encryptedLength(size));
		assertThat(decrypt(sealed, cipher.unwrap(key.wrapped(), id))).isEqualTo(plain);
	}

	@Test
	void tamperingTruncatingOrSwappingIdsFails() throws IOException {
		byte[] plain = random(2 * EvidenceCipher.CHUNK + 5);
		EvidenceCipher.FileKey key = cipher.newFileKey(id);
		byte[] sealed = encrypt(plain, key.raw());

		byte[] flipped = sealed.clone();
		flipped[100] ^= 1;
		assertThatThrownBy(() -> decrypt(flipped, key.raw())).isInstanceOf(IOException.class);

		// dropping the final chunk leaves a stream that looks complete but is not
		byte[] truncated = Arrays.copyOf(sealed, 4 + 2 * (EvidenceCipher.CHUNK + 16));
		assertThatThrownBy(() -> decrypt(truncated, key.raw())).isInstanceOf(IOException.class);

		assertThatThrownBy(() -> new EvidenceCipherTestSupport(cipher).decrypt(sealed, key.raw(), UUID.randomUUID()))
				.isInstanceOf(IOException.class);
		assertThatThrownBy(() -> cipher.unwrap(key.wrapped(), UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void theStoredBytesRevealNothingOfThePlaintext() throws IOException {
		byte[] plain = "%PDF-1.7 the very recognisable start of a document".getBytes();
		byte[] sealed = encrypt(plain, cipher.newFileKey(id).raw());

		assertThat(new String(sealed, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("PDF", "recognisable");
	}

	private byte[] encrypt(byte[] plain, byte[] key) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		cipher.encrypt(new ByteArrayInputStream(plain), out, key, id);
		return out.toByteArray();
	}

	private byte[] decrypt(byte[] sealed, byte[] key) throws IOException {
		return new EvidenceCipherTestSupport(cipher).decrypt(sealed, key, id);
	}

	private static byte[] random(int size) {
		byte[] b = new byte[size];
		ThreadLocalRandom.current().nextBytes(b);
		return b;
	}

	record EvidenceCipherTestSupport(EvidenceCipher cipher) {

		byte[] decrypt(byte[] sealed, byte[] key, UUID id) throws IOException {
			try (var in = cipher.decrypt(new ByteArrayInputStream(sealed), key, id)) {
				return in.readAllBytes();
			}
		}
	}
}
