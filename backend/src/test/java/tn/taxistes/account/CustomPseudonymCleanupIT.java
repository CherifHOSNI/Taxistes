package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class CustomPseudonymCleanupIT {

	@Autowired
	CustomPseudonymCleanup cleanup;

	@Autowired
	JdbcClient jdbc;

	@Test
	void namesSavedUnderOlderRulesAreReformattedOrDropped() {
		Instant t = Instant.parse("2026-01-01T00:00:00Z");
		UUID spaced = user("Ali Ben Salah", t);
		UUID older = user("Bou Said", t.plusSeconds(1));
		UUID clash = user("bou   said", t.plusSeconds(2)); // tidies up to the same name as the older one
		UUID rude = user("Kahba Sfax", t.plusSeconds(3));
		UUID phone = user("Sami 22 123 456", t.plusSeconds(4));
		UUID fine = user("Yasmine_Bizerte", t.plusSeconds(5));

		cleanup.run(null);

		assertThat(custom(spaced)).isEqualTo("Ali_Ben_Salah");
		assertThat(custom(older)).isEqualTo("Bou_Said");
		assertThat(custom(clash)).isEqualTo("bou_said_2");
		assertThat(custom(rude)).isNull();
		assertThat(custom(phone)).isNull();
		assertThat(custom(fine)).isEqualTo("Yasmine_Bizerte");
		// the generated pseudonym stays, so dropping a chosen name brings it back
		assertThat(jdbc.sql("SELECT pseudonym FROM app_user WHERE id = :id").param("id", rude).query(String.class).single())
				.startsWith("calm-fennec-");
	}

	private UUID user(String customPseudonym, Instant createdAt) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO app_user (id, pseudonym, custom_pseudonym, locale, status, created_at)
				VALUES (:id, :key, :custom, 'fr', 'ACTIVE', :createdAt)
				""")
				.param("id", id).param("key", "calm-fennec-" + id.toString().substring(0, 8))
				.param("custom", customPseudonym).param("createdAt", Timestamp.from(createdAt))
				.update();
		return id;
	}

	private String custom(UUID id) {
		return jdbc.sql("SELECT custom_pseudonym FROM app_user WHERE id = :id").param("id", id)
				.query(String.class).optional().orElse(null);
	}
}
