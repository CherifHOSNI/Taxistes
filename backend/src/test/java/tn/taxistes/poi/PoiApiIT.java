package tn.taxistes.poi;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.isOneOf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
class PoiApiIT {

	@Autowired
	MockMvc mvc;

	@Test
	void servesThePointsInTheCallersLanguageWithAnEtag() throws Exception {
		String etag = mvc.perform(get("/api/v1/pois").header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.attribution").value("© OpenStreetMap contributors (ODbL)"))
				.andExpect(jsonPath("$.pois.length()").value(greaterThan(100)))
				.andExpect(jsonPath("$.pois[*].kind",
						everyItem(isOneOf("AIRPORT", "TRAIN_STATION", "BUS_STATION", "FERRY_TERMINAL", "TAXI_RANK"))))
				.andExpect(jsonPath("$.pois[?(@.id == 'OSM-W94666415')].name").value(hasItem("Aéroport international de Tunis–Carthage")))
				.andExpect(header().string("Cache-Control", "max-age=86400, public"))
				.andReturn().getResponse().getHeader("ETag");

		mvc.perform(get("/api/v1/pois").header("Accept-Language", "fr").header("If-None-Match", etag))
				.andExpect(status().isNotModified());
		mvc.perform(get("/api/v1/pois").header("Accept-Language", "ar").header("If-None-Match", etag))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pois[?(@.id == 'OSM-W94666415')].name").value(hasItem("مطار تونس قرطاج الدولي")));
	}

	@Test
	void airBasesAreLeftOut() throws Exception {
		mvc.perform(get("/api/v1/pois").header("Accept-Language", "en"))
				.andExpect(jsonPath("$.pois[?(@.id == 'OSM-N1042031985')]").isEmpty());
	}
}
