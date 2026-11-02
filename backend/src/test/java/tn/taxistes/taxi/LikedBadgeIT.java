package tn.taxistes.taxi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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

/** The "liked by passengers" badge: 8 praise reports from 5 devices, 80 % positive, no serious problem in 12 months. */
@IntegrationTest
@Import(TestcontainersConfiguration.class)
class LikedBadgeIT {

	private static final String[] PRAISE = { "COURTEOUS", "FAIR_FARE", "CLEAN_TAXI", "GOOD_DRIVING" };

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void enoughPraiseFromSeveralDevicesEarnsTheBadgeAndASeriousProblemTakesItAway() throws Exception {
		String plate = plate();
		String[] devices = new String[5];
		for (int i = 0; i < devices.length; i++) {
			devices[i] = "badge-" + UUID.randomUUID();
		}
		for (int i = 0; i < 7; i++) {
			report(devices[i % devices.length], plate, PRAISE[i % PRAISE.length]);
		}
		liked(plate, false);

		report(devices[2], plate, "HELPFUL");
		liked(plate, true);

		// a minor problem does not take it away
		report("badge-" + UUID.randomUUID(), plate, "SMOKING");
		liked(plate, true);

		String abuse = report("badge-" + UUID.randomUUID(), plate, "VERBAL_ABUSE");
		liked(plate, false);

		// only the last 12 months count: an older serious problem no longer cancels it
		jdbc.sql("UPDATE report SET occurred_at = now() - interval '13 months' WHERE id = :id::uuid")
				.param("id", abuse).update();
		liked(plate, true);
	}

	@Test
	void praiseFromTooFewDevicesIsNotEnough() throws Exception {
		String plate = plate();
		String device = "badge-" + UUID.randomUUID();
		for (int i = 0; i < 12; i++) {
			report(i < 9 ? device : "badge-" + UUID.randomUUID(), plate, PRAISE[i % PRAISE.length]);
		}
		// 4 devices
		liked(plate, false);
	}

	private void liked(String plate, boolean expected) throws Exception {
		mvc.perform(get("/api/v1/taxis/lookup").param("plate", plate))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matches[0].liked").value(expected));
	}

	private String report(String installId, String plate, String type) throws Exception {
		String body = mvc.perform(post("/api/v1/reports").header("X-Install-Id", installId)
						.header("X-Client-Platform", "android")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"" + type + "\",\"plate\":\"" + plate + "\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	private static String plate() {
		return "6" + (10 + (int) (Math.random() * 89)) + " TU " + (1000 + (int) (Math.random() * 8999));
	}
}
