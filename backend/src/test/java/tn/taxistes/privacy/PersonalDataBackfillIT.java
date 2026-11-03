package tn.taxistes.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class PersonalDataBackfillIT {

	@Autowired
	PersonalDataBackfill backfill;

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void textsSavedBeforeMaskingAreMaskedInTheirOwnLanguage() throws Exception {
		UUID fr = report("fr");
		UUID ar = report("ar-TN");
		UUID clean = report("fr");
		// as saved before Phase 8
		setDescription(fr, "appelez le 98123456, www.taxi.tn");
		setDescription(ar, "كلمني ٩٨١٢٣٤٥٦");
		setDescription(clean, "il a refusé à 23h, le 12.03.2026");

		backfill.run(null);

		assertThat(description(fr)).isEqualTo("appelez le [numéro], [lien]");
		assertThat(description(ar)).isEqualTo("كلمني [نومرو]");
		assertThat(description(clean)).isEqualTo("il a refusé à 23h, le 12.03.2026");

		backfill.run(null); // nothing left to change
		assertThat(description(fr)).isEqualTo("appelez le [numéro], [lien]");
	}

	private UUID report(String language) throws Exception {
		String body = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("X-Client-Platform", "android").header("Accept-Language", language)
						.content("{\"incidentType\":\"OTHER\",\"description\":\"placeholder\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return UUID.fromString(JsonPath.read(body, "$.id"));
	}

	private void setDescription(UUID id, String text) {
		jdbc.sql("UPDATE report SET other_description = :t WHERE id = :id").param("t", text).param("id", id).update();
	}

	private String description(UUID id) {
		return jdbc.sql("SELECT other_description FROM report WHERE id = :id").param("id", id).query(String.class)
				.single();
	}
}
