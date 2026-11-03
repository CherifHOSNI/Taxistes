package tn.taxistes.taxonomy;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class IncidentTypeApiIT {

	@Autowired
	MockMvc mvc;

	@Test
	void listsSeededTypesInEnglishByDefault() throws Exception {
		mvc.perform(get("/api/v1/incident-types"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(10)))
				.andExpect(jsonPath("$[0].code").value("REFUSED_TO_STOP"))
				.andExpect(jsonPath("$[0].label").value("Refused to stop"))
				.andExpect(jsonPath("$[0].severity").value(2))
				.andExpect(jsonPath("$[0].polarity").value("NEGATIVE"))
				.andExpect(jsonPath("$[*].code", hasItem("ACCIDENT")))
				.andExpect(jsonPath("$[-1].code").value("OTHER"));
	}

	@Test
	void positiveTypesAreListedOnlyWhenAskedFor() throws Exception {
		mvc.perform(get("/api/v1/incident-types").param("polarity", "POSITIVE").header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(8)))
				.andExpect(jsonPath("$[0].code").value("GOOD_DRIVING"))
				.andExpect(jsonPath("$[0].label").value("Bonne conduite"))
				.andExpect(jsonPath("$[1].label").value("Tarif conforme"))
				.andExpect(jsonPath("$[*].polarity", everyItem(is("POSITIVE"))));

		mvc.perform(get("/api/v1/incident-types").param("polarity", "all"))
				.andExpect(jsonPath("$", hasSize(18)));

		mvc.perform(get("/api/v1/incident-types").param("polarity", "neutral"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("taxonomy.polarity.unknown"));
	}

	@Test
	void followsAcceptLanguage() throws Exception {
		mvc.perform(get("/api/v1/incident-types").header("Accept-Language", "fr"))
				.andExpect(jsonPath("$[0].label").value("Refus de s'arrêter"));

		mvc.perform(get("/api/v1/incident-types").header("Accept-Language", "ar-TN"))
				.andExpect(jsonPath("$[0].label").value("ما حبش يوقف"));

		// plain Arabic is served the Tunisian strings
		mvc.perform(get("/api/v1/incident-types").header("Accept-Language", "ar"))
				.andExpect(jsonPath("$[0].label").value("ما حبش يوقف"));

		// anything else falls back to English
		mvc.perform(get("/api/v1/incident-types").header("Accept-Language", "de-DE"))
				.andExpect(jsonPath("$[0].label").value("Refused to stop"));
	}
}
