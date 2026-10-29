package tn.taxistes.geo;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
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
class AreaApiIT {

	@Autowired
	MockMvc mvc;

	@Test
	void listsTheGovernoratesSortedByLocalName() throws Exception {
		mvc.perform(get("/api/v1/areas").header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(24)))
				.andExpect(jsonPath("$[0].name").value("Ariana"))
				.andExpect(jsonPath("$[*].code", hasItem("TN-11")));

		mvc.perform(get("/api/v1/areas?level=GOVERNORATE").header("Accept-Language", "ar-TN"))
				.andExpect(jsonPath("$", hasSize(24)))
				.andExpect(jsonPath("$[*].name", hasItem("تونس")));
	}

	@Test
	void rejectsAnUnknownLevel() throws Exception {
		mvc.perform(get("/api/v1/areas?level=PLANET")).andExpect(status().isBadRequest());
	}
}
