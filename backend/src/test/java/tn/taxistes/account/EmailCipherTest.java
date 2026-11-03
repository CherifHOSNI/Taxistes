package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.security.Hashing;

class EmailCipherTest {

	static TaxistesProperties props(String emailKey) {
		return new TaxistesProperties(new TaxistesProperties.Security("test-pepper", false, List.of(),
				new TaxistesProperties.Jwt(null), emailKey), null, null, null, null, null, null, null, null, null);
	}

	final TaxistesProperties props = props(Base64.getEncoder().encodeToString(new byte[32]));
	final EmailCipher cipher = new EmailCipher(props, new Hashing(props));

	@Test
	void roundTripsAndIsBoundToItsOwner() {
		UUID owner = UUID.randomUUID();
		byte[] blob = cipher.encrypt("someone@example.tn", owner);

		assertThat(new String(blob, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("someone");
		assertThat(cipher.decrypt(blob, owner)).isEqualTo("someone@example.tn");
		assertThatThrownBy(() -> cipher.decrypt(blob, UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
		// fresh IV every time
		assertThat(cipher.encrypt("someone@example.tn", owner)).isNotEqualTo(blob);
	}

	@Test
	void lookupHashIgnoresCaseAndSpaces() {
		assertThat(cipher.hash(EmailCipher.normalize("  Someone@Example.TN ")))
				.isEqualTo(cipher.hash(EmailCipher.normalize("someone@example.tn")));
	}

	@Test
	void masksAddresses() {
		assertThat(EmailCipher.mask("cherif@gmail.com")).isEqualTo("c***@gmail.com");
		assertThat(EmailCipher.mask("nonsense")).isEqualTo("***");
	}

	@Test
	void fallsBackToAKeyDerivedFromThePepperButRejectsBadKeys() {
		TaxistesProperties noKey = props(null);
		EmailCipher derived = new EmailCipher(noKey, new Hashing(noKey));
		UUID owner = UUID.randomUUID();
		assertThat(derived.decrypt(derived.encrypt("a@b.tn", owner), owner)).isEqualTo("a@b.tn");

		TaxistesProperties shortKey = props(Base64.getEncoder().encodeToString(new byte[16]));
		assertThatThrownBy(() -> new EmailCipher(shortKey, new Hashing(shortKey)))
				.isInstanceOf(IllegalStateException.class);
	}
}
