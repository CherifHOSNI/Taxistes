package tn.taxistes.help;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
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
class RightsApiIT {

	@Autowired
	MockMvc mvc;

	@Test
	void servesTheDraftInEnglishByDefault() throws Exception {
		mvc.perform(get("/api/v1/rights"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.locale").value("en"))
				.andExpect(jsonPath("$.title").value("Your rights as a passenger"))
				.andExpect(jsonPath("$.provisional").value(true))
				.andExpect(jsonPath("$.updatedOn").value("2026-10-31"))
				.andExpect(jsonPath("$.sections", hasSize(5)))
				.andExpect(jsonPath("$.sections[0].id").value("safety"))
				.andExpect(jsonPath("$.sections[0].paragraphs[0]", startsWith("If you feel unsafe")));
	}

	@Test
	void followsAcceptLanguageWithTheSameSections() throws Exception {
		mvc.perform(get("/api/v1/rights").header("Accept-Language", "fr"))
				.andExpect(jsonPath("$.locale").value("fr"))
				.andExpect(jsonPath("$.title").value("Vos droits de passager"))
				.andExpect(jsonPath("$.sections[*].id").value(contains(
						"safety", "meter", "evidence", "complaint", "taxistes")));

		mvc.perform(get("/api/v1/rights").header("Accept-Language", "ar"))
				.andExpect(jsonPath("$.locale").value("ar-TN"))
				.andExpect(jsonPath("$.title").value("حقوقك كراكب"))
				.andExpect(jsonPath("$.sections", hasSize(5)));
	}
}
