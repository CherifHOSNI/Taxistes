package tn.taxistes.attestation;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.common.TaxistesProperties.Apple;
import tn.taxistes.common.TaxistesProperties.Attestation;
import tn.taxistes.common.TaxistesProperties.Play;
import tn.taxistes.common.TaxistesProperties.Turnstile;

class AttestationStartupCheckTest {

	static final Play PLAY = new Play("tn.taxistes", "{…}", Duration.ofSeconds(60), "", "");
	static final Apple APPLE = new Apple("TEAM.tn.taxistes.app", false, null);
	static final Turnstile TURNSTILE = new Turnstile("site", "secret", "");

	@Test
	void testModeNeverRunsUnderTheProdProfile() {
		assertThatThrownBy(() -> check(new Attestation(true, true, PLAY, APPLE, TURNSTILE), "prod"))
				.hasMessageContaining("test-mode");
	}

	@Test
	void prodRequiresAttestationWithEveryVerifier() {
		assertThatThrownBy(() -> check(new Attestation(false, false, PLAY, APPLE, TURNSTILE), "prod"))
				.hasMessageContaining("required");
		assertThatThrownBy(() -> check(new Attestation(true, false, PLAY, new Apple("", false, null), TURNSTILE), "prod"))
				.hasMessageContaining("apple.app-id");
		assertThatCode(() -> check(new Attestation(true, false, PLAY, APPLE, TURNSTILE), "prod"))
				.doesNotThrowAnyException();
	}

	@Test
	void developmentRunsWithNothingConfigured() {
		Attestation none = new Attestation(false, false, new Play("tn.taxistes", "", Duration.ofSeconds(60), "", ""),
				new Apple("", false, null), new Turnstile("", "", ""));
		assertThatCode(() -> check(none)).doesNotThrowAnyException();
	}

	private static void check(Attestation attestation, String... profiles) {
		MockEnvironment env = new MockEnvironment();
		env.setActiveProfiles(profiles);
		new AttestationStartupCheck(new TaxistesProperties(null, null, null, attestation, null, null, null, null, null, null), env)
				.afterPropertiesSet();
	}
}
