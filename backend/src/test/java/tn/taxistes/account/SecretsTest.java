package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SecretsTest {

	@Test
	void recoveryCodeIsFourGroupsOfCrockfordBase32() {
		String code = Secrets.recoveryCode();
		assertThat(code).matches("[0-9A-HJKMNP-TV-Z]{5}(-[0-9A-HJKMNP-TV-Z]{5}){3}");
		assertThat(Secrets.recoveryCode()).isNotEqualTo(code);
	}

	@Test
	void typedRecoveryCodesAreForgiving() {
		assertThat(Secrets.normalizeRecoveryCode(" 7k3qp-m2x9a 0rz4t-h8wvn "))
				.isEqualTo(Secrets.normalizeRecoveryCode("7K3QP-M2X9A-0RZ4T-H8WVN"))
				.isEqualTo("7K3QPM2X9A0RZ4TH8WVN");
		assertThat(Secrets.normalizeRecoveryCode("O1IL")).isEqualTo("0111");
		assertThat(Secrets.normalizeRecoveryCode(null)).isEmpty();
	}

	@Test
	void tokensAndEmailCodesHaveTheExpectedShape() {
		assertThat(Secrets.token()).matches("[A-Za-z0-9_-]{43}");
		assertThat(Secrets.emailCode()).matches("\\d{8}");
		assertThat(Secrets.sha256("abc")).hasSize(64);
	}
}
