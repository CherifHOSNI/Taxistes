package tn.taxistes.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class ReportRetentionIT {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ReportRetentionJob job;

	@Test
	void closedReportsAreDeletedAndOldReportsScrubbed() throws Exception {
		String plate = "4" + (100 + (int) (Math.random() * 800)) + " TU " + (1000 + (int) (Math.random() * 8000));
		UUID withdrawnLongAgo = create(plate);
		UUID withdrawnRecently = create(plate);
		UUID removedLongAgo = create(plate);
		UUID oldPublished = create(plate);
		UUID recentPublished = create(plate);

		jdbc.sql("UPDATE report SET status = 'WITHDRAWN', status_changed_at = now() - interval '31 days' WHERE id = :id")
				.param("id", withdrawnLongAgo).update();
		jdbc.sql("UPDATE report SET status = 'WITHDRAWN', status_changed_at = now() - interval '29 days' WHERE id = :id")
				.param("id", withdrawnRecently).update();
		jdbc.sql("UPDATE report SET status = 'REMOVED', status_changed_at = now() - interval '40 days' WHERE id = :id")
				.param("id", removedLongAgo).update();
		jdbc.sql("UPDATE report SET created_at = now() - interval '366 days' WHERE id = :id")
				.param("id", oldPublished).update();

		job.purge();

		assertThat(exists(withdrawnLongAgo)).isFalse();
		assertThat(exists(removedLongAgo)).isFalse();
		assertThat(exists(withdrawnRecently)).isTrue();

		Map<String, Object> old = row(oldPublished);
		assertThat(old.get("anon_install_hash")).isNull();
		assertThat(old.get("other_description")).isNull();
		assertThat(old.get("status")).isEqualTo("PUBLISHED");
		assertThat(old.get("taxi_id")).isNotNull();

		Map<String, Object> recent = row(recentPublished);
		assertThat(recent.get("anon_install_hash")).isNotNull();
		assertThat(recent.get("other_description")).isEqualTo("Retention test");
	}

	@Test
	void taxisAreKeptWhenTheirLastReportIsDeleted() throws Exception {
		UUID report = create("4" + (100 + (int) (Math.random() * 800)) + " TU 9" + (100 + (int) (Math.random() * 800)));
		UUID taxi = (UUID) row(report).get("taxi_id");
		jdbc.sql("UPDATE report SET status = 'WITHDRAWN', status_changed_at = now() - interval '31 days' WHERE id = :id")
				.param("id", report).update();

		job.purge();

		assertThat(exists(report)).isFalse();
		assertThat(jdbc.sql("SELECT count(*) FROM taxi WHERE id = :id").param("id", taxi).query(Long.class).single())
				.isOne();
	}

	@Test
	void statusChangesAreTimestamped() {
		assertThat(jdbc.sql("SELECT count(*) FROM report WHERE status_changed_at IS NULL").query(Long.class).single())
				.isZero();
	}

	private UUID create(String plate) throws Exception {
		String body = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("X-Client-Platform", "android")
						.header("X-Install-Id", "retention-" + UUID.randomUUID())
						.content("{\"incidentType\":\"OTHER\",\"description\":\"Retention test\",\"plate\":\"" + plate + "\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return UUID.fromString(JsonPath.read(body, "$.id"));
	}

	private boolean exists(UUID id) {
		return jdbc.sql("SELECT count(*) FROM report WHERE id = :id").param("id", id).query(Long.class).single() > 0;
	}

	private Map<String, Object> row(UUID id) {
		return jdbc.sql("SELECT * FROM report WHERE id = :id").param("id", id).query().singleRow();
	}
}
