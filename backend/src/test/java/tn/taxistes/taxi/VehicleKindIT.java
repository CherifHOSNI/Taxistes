package tn.taxistes.taxi;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

/** Louages and taxis collectifs, step 1: a vehicle kind on reports and taxis, and types that apply to some kinds. */
@IntegrationTest
@Import(TestcontainersConfiguration.class)
class VehicleKindIT {

	@Autowired
	MockMvc mvc;

	@Test
	void theTaxonomyListsTaxiTypesByDefaultAndEachKindItsOwn() throws Exception {
		// apps that predate louages keep the taxi list
		mvc.perform(get("/api/v1/incident-types"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].code", hasItems("METER_OFF_OVERCHARGE", "REFUSED_DESTINATION")))
				.andExpect(jsonPath("$[*].code", not(hasItem("OVERLOADED"))));

		mvc.perform(get("/api/v1/incident-types").param("vehicleKind", "LOUAGE").header("Accept-Language", "fr"))
				.andExpect(jsonPath("$[*].code", hasItems("OVERLOADED", "DROPPED_BEFORE_DESTINATION",
						"FARE_ABOVE_TARIFF", "DANGEROUS_DRIVING")))
				.andExpect(jsonPath("$[*].code", not(hasItem("METER_OFF_OVERCHARGE"))))
				.andExpect(jsonPath("$[*].code", not(hasItem("REFUSED_TO_STOP"))))
				.andExpect(jsonPath("$[?(@.code == 'OVERLOADED')].label").value("Passagers en surnombre"));

		mvc.perform(get("/api/v1/incident-types").param("vehicleKind", "COLLECTIVE"))
				.andExpect(jsonPath("$[*].code", hasItems("REFUSED_TO_STOP", "OVERLOADED")))
				.andExpect(jsonPath("$[*].code", not(hasItem("REFUSED_DESTINATION"))));

		mvc.perform(get("/api/v1/incident-types").param("vehicleKind", "ALL").param("polarity", "ALL"))
				.andExpect(jsonPath("$[*].vehicleKinds", everyItem(notNullValue())))
				.andExpect(jsonPath("$[?(@.code == 'METER_OFF_OVERCHARGE')].vehicleKinds[*]").value("TAXI"))
				.andExpect(jsonPath("$[?(@.code == 'FAIR_FARE')].vehicleKinds[*]", hasItems("TAXI", "COLLECTIVE", "LOUAGE")));

		mvc.perform(get("/api/v1/incident-types").param("vehicleKind", "BUS"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("taxonomy.vehicleKind.unknown"));
	}

	@Test
	void aTypeMustApplyToTheKindOfVehicle() throws Exception {
		send(plate(), "METER_OFF_OVERCHARGE", "LOUAGE")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.type.notForVehicle"));
		send(plate(), "OVERLOADED", null) // no kind given: a taxi, which has no such problem
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.type.notForVehicle"));
	}

	@Test
	void aLouageReportShowsItsKindOnTheCardAndTheTaxi() throws Exception {
		String plate = plate();
		String id = JsonPath.read(send(plate, "OVERLOADED", "LOUAGE").andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.id");

		mvc.perform(get("/api/v1/reports/{id}", id)).andExpect(jsonPath("$.vehicleKind").value("LOUAGE"));
		// the tests run with the §9.12 threshold (3 reports, 2 devices) before a taxi is shown
		send(plate, "FARE_ABOVE_TARIFF", "LOUAGE").andExpect(status().isCreated());
		send(plate, "DANGEROUS_DRIVING", "LOUAGE").andExpect(status().isCreated());
		kind(plate, "LOUAGE");
	}

	@Test
	void aVehicleIsTheKindMostOfItsReportsGive() throws Exception {
		String plate = plate();
		send(plate, "OVERLOADED", "LOUAGE").andExpect(status().isCreated());
		send(plate, "SMOKING", "LOUAGE").andExpect(status().isCreated());
		// one report calling it a taxi doesn't change it
		send(plate, "SMOKING", null).andExpect(status().isCreated());
		kind(plate, "LOUAGE");

		// a tie goes to the latest
		send(plate, "SMOKING", "TAXI").andExpect(status().isCreated());
		kind(plate, "TAXI");
	}

	private void kind(String plate, String expected) throws Exception {
		mvc.perform(get("/api/v1/taxis/lookup").param("plate", plate))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matches[0].vehicleKind").value(expected));
	}

	private ResultActions send(String plate, String type, String kind) throws Exception {
		String vehicle = kind == null ? "" : ",\"vehicleKind\":\"" + kind + "\"";
		return mvc.perform(post("/api/v1/reports").header("X-Install-Id", "kind-" + UUID.randomUUID())
				.header("X-Client-Platform", "android")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"incidentType\":\"" + type + "\",\"plate\":\"" + plate + "\"" + vehicle + "}"));
	}

	private static String plate() {
		return "7" + (10 + (int) (Math.random() * 89)) + " TU " + (1000 + (int) (Math.random() * 8999));
	}
}
