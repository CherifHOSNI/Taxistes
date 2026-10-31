package tn.taxistes.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProductionStartupCheckTest {

	static final TaxistesProperties.Security GOOD = new TaxistesProperties.Security(
			"x".repeat(48), true, List.of("https://taxistes.tn"), new TaxistesProperties.Jwt("{\"kty\":\"EC\"}"),
			"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");

	static final TaxistesProperties.Security DEV = new TaxistesProperties.Security(
			TaxistesProperties.Security.DEFAULT_PEPPER, false, List.of("http://localhost:4200"),
			new TaxistesProperties.Jwt(""), "");

	@Test
	void aCompleteProductionConfigurationStarts() {
		assertThatCode(() -> check(GOOD, prodEnv())).doesNotThrowAnyException();
	}

	@Test
	void developmentDefaultsAreRefusedUnderProd() {
		MockEnvironment env = prodEnv().withProperty("spring.datasource.password", "taxistes")
				.withProperty("springdoc.swagger-ui.enabled", "true");

		List<String> problems = new ProductionStartupCheck(props(DEV), env).problems();

		assertThat(problems).hasSize(7);
		assertThat(String.join("\n", problems)).contains("TAXISTES_PEPPER", "TAXISTES_JWT_JWK", "TAXISTES_EMAIL_KEY",
				"DB_PASSWORD", "TAXISTES_TRUST_PROXY", "http://localhost:4200", "Swagger");
		assertThatThrownBy(() -> check(DEV, env)).hasMessageStartingWith("Refusing to start under the prod profile");
	}

	@Test
	void developmentIsNotChecked() {
		assertThatCode(() -> check(DEV, new MockEnvironment())).doesNotThrowAnyException();
	}

	private static MockEnvironment prodEnv() {
		MockEnvironment env = new MockEnvironment()
				.withProperty("spring.datasource.password", "a-long-random-password")
				.withProperty("springdoc.swagger-ui.enabled", "false")
				.withProperty("springdoc.api-docs.enabled", "false");
		env.setActiveProfiles("prod");
		return env;
	}

	private static void check(TaxistesProperties.Security security, MockEnvironment env) {
		new ProductionStartupCheck(props(security), env).afterPropertiesSet();
	}

	private static TaxistesProperties props(TaxistesProperties.Security security) {
		return new TaxistesProperties(security, null, null, null, null, null, null, null, null);
	}
}
