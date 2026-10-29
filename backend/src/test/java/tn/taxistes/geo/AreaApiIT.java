package tn.taxistes.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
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
class AreaApiIT {

	@Autowired
	MockMvc mvc;

	@Autowired
	AreaLocator locator;

	@Test
	void listsTheGovernoratesSortedByLocalName() throws Exception {
		mvc.perform(get("/api/v1/areas").header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(24)))
				.andExpect(jsonPath("$[0].name").value("Ariana"))
				.andExpect(jsonPath("$[0].level").value("GOVERNORATE"))
				.andExpect(jsonPath("$[*].code", hasItem("TN-11")));

		mvc.perform(get("/api/v1/areas?level=GOVERNORATE").header("Accept-Language", "ar-TN"))
				.andExpect(jsonPath("$", hasSize(24)))
				.andExpect(jsonPath("$[*].name", hasItem("تونس")));
	}

	@Test
	void listsTheChildrenOfAnArea() throws Exception {
		mvc.perform(get("/api/v1/areas").param("parent", "TN-12").param("level", "DELEGATION"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].code", hasItem("TN-12-51")))
				.andExpect(jsonPath("$[*].level", everyItem(is("DELEGATION"))))
				.andExpect(jsonPath("$[0].parent.code").value("TN-12"));

		mvc.perform(get("/api/v1/areas").param("parent", "OSM-R7209680").param("level", "NEIGHBOURHOOD"))
				.andExpect(jsonPath("$[*].code", hasItem("OSM-N1164941677")));

		mvc.perform(get("/api/v1/areas").param("parent", "TN-99")).andExpect(status().isNotFound());
	}

	@Test
	void searchesInTheThreeLanguagesIgnoringAccentsAndArabicVariants() throws Exception {
		mvc.perform(get("/api/v1/areas").param("q", "menzah 6").header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].code").value("OSM-N1164941677"))
				.andExpect(jsonPath("$[0].name").value("El Menzah 6"))
				.andExpect(jsonPath("$[0].parent.code").value("OSM-R7209680"));

		// "Béja" typed without the accent
		mvc.perform(get("/api/v1/areas").param("q", "beja").param("level", "GOVERNORATE"))
				.andExpect(jsonPath("$[0].code").value("TN-31"));

		// أريانة typed with a bare alif and a final ه instead of ة
		mvc.perform(get("/api/v1/areas").param("q", "اريانه").param("level", "GOVERNORATE"))
				.andExpect(jsonPath("$[0].code").value("TN-12"));

		mvc.perform(get("/api/v1/areas").param("q", "sfax").param("limit", "3"))
				.andExpect(jsonPath("$", hasSize(lessThanOrEqualTo(3))));
	}

	@Test
	void describesOneAreaWithItsAncestors() throws Exception {
		mvc.perform(get("/api/v1/areas/{code}", "OSM-N1164941677").header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.level").value("NEIGHBOURHOOD"))
				.andExpect(jsonPath("$.parent.code").value("OSM-R7209680"))
				.andExpect(jsonPath("$.municipality.code").value("OSM-R7209680"))
				.andExpect(jsonPath("$.delegation.code").value("TN-12-51"))
				.andExpect(jsonPath("$.governorate.code").value("TN-12"))
				.andExpect(jsonPath("$.governorate.name").value("Ariana"))
				.andExpect(jsonPath("$.centroid.lat").isNumber());

		mvc.perform(get("/api/v1/areas/{code}", "NOPE"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("area.notFound"));
	}

	@Test
	void theBundleIsVersionedByETag() throws Exception {
		String etag = mvc.perform(get("/api/v1/areas/bundle"))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "max-age=86400, public"))
				.andExpect(jsonPath("$.version").isString())
				.andExpect(jsonPath("$.areas[?(@.code == 'TN-11')].polygons").value(hasItem((Object) null)))
				.andExpect(jsonPath("$.areas[?(@.code == 'TN-12-51')].governorate").value(hasItem("TN-12")))
				.andExpect(jsonPath("$.areas[?(@.code == 'OSM-N1164941677')].municipality").value(hasItem("OSM-R7209680")))
				.andReturn().getResponse().getHeader("ETag");
		assertThat(etag).startsWith("W/\"codab-");

		mvc.perform(get("/api/v1/areas/bundle").header("If-None-Match", etag))
				.andExpect(status().isNotModified());
	}

	@Test
	void pointsFollowTheDocumentedRules() {
		// inside the polygon of nothing but the municipality: the nearest point-only quartier within 1.5 km
		Placement menzah = locator.locate(GeoUtils.point(10.1631, 36.8497));
		assertThat(menzah.area().getCode()).isEqualTo("OSM-N1164941677");
		assertThat(menzah.municipality().getCode()).isEqualTo("OSM-R7209680");
		assertThat(menzah.delegation().getCode()).isEqualTo("TN-12-51");
		assertThat(menzah.governorate().getCode()).isEqualTo("TN-12");
		assertThat(menzah.publicArea().getCode()).isEqualTo("OSM-R7209680");

		// at sea: nothing
		assertThat(locator.locate(GeoUtils.point(11.5, 37.5))).isEqualTo(Placement.NONE);

		// a picked quartier inherits its derived ancestors
		Placement picked = locator.of(locator.require("OSM-N1164941677"));
		assertThat(picked.governorate().getCode()).isEqualTo("TN-12");
		assertThat(picked.delegation().getCode()).isEqualTo("TN-12-51");
	}

	@Test
	void rejectsAnUnknownLevel() throws Exception {
		mvc.perform(get("/api/v1/areas?level=PLANET")).andExpect(status().isBadRequest());
	}
}
