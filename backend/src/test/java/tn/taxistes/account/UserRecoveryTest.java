package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserRecoveryTest {

	final Instant now = Instant.parse("2026-10-29T10:00:00Z");

	@Test
	void emailCodeIsSingleUse() {
		UserRecovery r = new UserRecovery(UUID.randomUUID(), null);
		r.startEmailCode("good", now.plus(Duration.ofMinutes(15)));

		assertThat(r.consumeEmailCode("good", now, 5)).isTrue();
		assertThat(r.consumeEmailCode("good", now, 5)).isFalse();
	}

	@Test
	void emailCodeExpiresAndLocksAfterTooManyAttempts() {
		UserRecovery r = new UserRecovery(UUID.randomUUID(), null);
		r.startEmailCode("good", now.plus(Duration.ofMinutes(15)));
		assertThat(r.consumeEmailCode("good", now.plus(Duration.ofMinutes(16)), 5)).isFalse();

		r.startEmailCode("good", now.plus(Duration.ofMinutes(15)));
		for (int i = 0; i < 5; i++) {
			assertThat(r.consumeEmailCode("bad", now, 5)).isFalse();
		}
		assertThat(r.consumeEmailCode("good", now, 5)).as("locked after 5 wrong codes").isFalse();
	}
}
