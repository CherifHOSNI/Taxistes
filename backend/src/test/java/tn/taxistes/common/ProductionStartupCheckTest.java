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

	static final TaxistesProperties.Evidence S3_EVIDENCE = evidence("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
			TaxistesProperties.Evidence.Store.S3, new TaxistesProperties.Evidence.S3("https://s3.example.tn", "garage",
					"taxistes-evidence", "GK123", "secret", true));

	static final TaxistesProperties.Evidence LOCAL_EVIDENCE = evidence("", TaxistesProperties.Evidence.Store.LOCAL,
			new TaxistesProperties.Evidence.S3("", "garage", "taxistes-evidence", "", "", true));

	static TaxistesProperties.Evidence evidence(String key, TaxistesProperties.Evidence.Store store,
			TaxistesProperties.Evidence.S3 s3) {
		return new TaxistesProperties.Evidence(key, java.time.Duration.ofHours(24), 3, null, null, null, null, store,
				"data/evidence", s3);
	}

	@Test
	void evidenceMustLiveOnAnotherHostOverHttps() {
		var plainHttp = evidence("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", TaxistesProperties.Evidence.Store.S3,
				new TaxistesProperties.Evidence.S3("http://garage:3900", "garage", "taxistes-evidence", "", "", true));

		List<String> problems = new ProductionStartupCheck(props(GOOD, plainHttp), prodEnv()).problems();

		assertThat(problems).hasSize(2);
		assertThat(String.join("\n", problems)).contains("TAXISTES_EVIDENCE_S3_ENDPOINT", "_ACCESS_KEY");
	}

	@Test
	void aCompleteProductionConfigurationStarts() {
		assertThatCode(() -> check(GOOD, prodEnv())).doesNotThrowAnyException();
	}

	@Test
	void developmentDefaultsAreRefusedUnderProd() {
		MockEnvironment env = prodEnv().withProperty("spring.datasource.password", "taxistes")
				.withProperty("springdoc.swagger-ui.enabled", "true");

		List<String> problems = new ProductionStartupCheck(props(DEV, LOCAL_EVIDENCE), env).problems();

		assertThat(problems).hasSize(9);
		assertThat(String.join("\n", problems)).contains("TAXISTES_PEPPER", "TAXISTES_JWT_JWK", "TAXISTES_EMAIL_KEY",
				"DB_PASSWORD", "TAXISTES_TRUST_PROXY", "http://localhost:4200", "Swagger", "TAXISTES_EVIDENCE_KEY",
				"TAXISTES_EVIDENCE_STORE");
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
		new ProductionStartupCheck(props(security, security == GOOD ? S3_EVIDENCE : LOCAL_EVIDENCE), env)
				.afterPropertiesSet();
	}

	private static TaxistesProperties props(TaxistesProperties.Security security, TaxistesProperties.Evidence evidence) {
		return new TaxistesProperties(security, null, null, null, null, null, null, null, null, evidence);
	}
}
