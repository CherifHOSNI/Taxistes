package tn.taxistes.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.in;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class ReportApiIT {

	// Avenue Habib Bourguiba, Tunis — inside governorate TN-11
	static final String TUNIS_POINT = "{\"lat\": 36.80651, \"lon\": 10.18149}";
	// Sfax medina — inside TN-61
	static final String SFAX_POINT = "{\"lat\": 34.7406, \"lon\": 10.7603}";
	// Mediterranean, off Cap Bon — no governorate
	static final String SEA_POINT = "{\"lat\": 37.5, \"lon\": 11.5}";
	// a street in El Menzah 6 (quartier OSM node 1164941677, municipality Ariana Ville, governorate Ariana)
	static final String MENZAH6_POINT = "{\"lat\": 36.8497, \"lon\": 10.1631}";

	static String approx(String point) {
		return "{\"mode\":\"APPROXIMATE\",\"point\":" + point + "}";
	}

	static String exact(String point) {
		return "{\"mode\":\"EXACT\",\"point\":" + point + "}";
	}

	static String area(String code) {
		return "{\"mode\":\"AREA\",\"areaCode\":\"" + code + "\"}";
	}

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void anonymousReportIsPlacedInGovernorateAndCoarsened() throws Exception {
		MvcResult created = mvc.perform(post("/api/v1/reports")
						.contentType(MediaType.APPLICATION_JSON)
						.header("Accept-Language", "ar-TN")
						.header("X-Install-Id", "test-install-1")
						.header("X-Client-Platform", "android")
						.content("{\"incidentType\":\"REFUSED_TO_STOP\",\"location\":" + approx(TUNIS_POINT) + "}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", startsWith("http://localhost/api/v1/reports/")))
				.andExpect(jsonPath("$.status").value("PUBLISHED"))
				.andExpect(jsonPath("$.locationMode").value("APPROXIMATE"))
				.andExpect(jsonPath("$.governorate.code").value("TN-11"))
				.andExpect(jsonPath("$.governorate.name").value("تونس"))
				.andReturn();

		String id = idOf(created);
		mvc.perform(get("/api/v1/reports/{id}", id).header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.author").doesNotExist()) // sent without an account
				.andExpect(jsonPath("$.incidentType").value("REFUSED_TO_STOP"))
				.andExpect(jsonPath("$.governorate.name").value("Tunis"))
				// snapped to the 0.001° grid, never the exact pin
				.andExpect(jsonPath("$.location.lat").value(36.807))
				.andExpect(jsonPath("$.location.lon").value(10.181))
				.andExpect(jsonPath("$.locationMode").value("APPROXIMATE"))
				.andExpect(jsonPath("$.area.level").value("MUNICIPALITY"))
				.andExpect(jsonPath("$.description").doesNotExist());
	}

	@Test
	void exactLocationIsKeptButNeverServedPublicly() throws Exception {
		MvcResult created = mvc.perform(post("/api/v1/reports")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"VERBAL_ABUSE\",\"location\":" + exact(TUNIS_POINT) + "}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.locationMode").value("EXACT"))
				.andReturn();

		mvc.perform(get("/api/v1/reports/{id}", idOf(created)))
				.andExpect(jsonPath("$.location.lat").value(36.807))
				.andExpect(jsonPath("$.location.lon").value(10.181))
				.andExpect(jsonPath("$.locationMode").value("EXACT"));
	}

	@Test
	void aPointIsPlacedInQuartierMunicipalityDelegationAndGovernorate() throws Exception {
		MvcResult created = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("Accept-Language", "fr")
						.content("{\"incidentType\":\"HARASSMENT\",\"location\":" + exact(MENZAH6_POINT) + "}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.area.code").value("OSM-N1164941677"))
				.andExpect(jsonPath("$.area.name").value("El Menzah 6"))
				.andExpect(jsonPath("$.area.level").value("NEIGHBOURHOOD"))
				.andExpect(jsonPath("$.governorate.code").value("TN-12"))
				.andReturn();

		// the public card never names the quartier, only the municipality
		mvc.perform(get("/api/v1/reports/{id}", idOf(created)).header("Accept-Language", "fr"))
				.andExpect(jsonPath("$.area.code").value("OSM-R7209680"))
				.andExpect(jsonPath("$.area.level").value("MUNICIPALITY"))
				.andExpect(jsonPath("$.governorate.name").value("Ariana"));

		mvc.perform(get("/api/v1/stats/areas").param("level", "DELEGATION").param("types", "HARASSMENT"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.areas[?(@.code == 'TN-12-51')].count").value(hasItem(greaterThanOrEqualTo(1))));
	}

	@Test
	void anAreaReportCarriesNoCoordinatesButCountsInItsAreaAndAncestors() throws Exception {
		MvcResult created = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("Accept-Language", "ar-TN")
						.content("{\"incidentType\":\"REFUSED_DESTINATION\",\"location\":" + area("TN-12-51") + "}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.locationMode").value("AREA"))
				.andExpect(jsonPath("$.area.code").value("TN-12-51"))
				.andExpect(jsonPath("$.area.level").value("DELEGATION"))
				.andExpect(jsonPath("$.governorate.code").value("TN-12"))
				.andExpect(jsonPath("$.governorate.name").value("أريانة"))
				.andReturn();

		mvc.perform(get("/api/v1/reports/{id}", idOf(created)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.locationMode").value("AREA"))
				.andExpect(jsonPath("$.location").doesNotExist())
				.andExpect(jsonPath("$.area.code").value("TN-12-51"));

		// not a pin on the map…
		mvc.perform(get("/api/v1/reports").param("bbox", "9.9,36.6,10.6,37.2").param("types", "REFUSED_DESTINATION"))
				.andExpect(jsonPath("$.features", hasSize(0)));
		// …but counted in its délégation and its governorate
		mvc.perform(get("/api/v1/stats/areas").param("level", "DELEGATION").param("types", "REFUSED_DESTINATION"))
				.andExpect(jsonPath("$.areas[?(@.code == 'TN-12-51')].count").value(hasItem(1)));
		mvc.perform(get("/api/v1/stats/areas").param("level", "GOVERNORATE").param("types", "REFUSED_DESTINATION")
						.param("bbox", "10.0,36.7,10.4,37.0").header("Accept-Language", "fr"))
				.andExpect(jsonPath("$.areas[0].code").value("TN-12"))
				.andExpect(jsonPath("$.areas[0].name").value("Ariana"))
				.andExpect(jsonPath("$.areas[0].count").value(1))
				.andExpect(jsonPath("$.areas[0].centroid.lat").isNumber());
	}

	@Test
	void locationModesRejectTheWrongFields() throws Exception {
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"location\":{\"mode\":\"AREA\",\"areaCode\":\"TN-11\",\"point\":" + TUNIS_POINT + "}}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.location.area"));
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"location\":{\"mode\":\"AREA\"}}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.location.area"));
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"location\":{\"mode\":\"EXACT\"}}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.location.point"));
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"location\":{\"point\":" + TUNIS_POINT + "}}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors").isArray());
	}

	@Test
	void approximatePointsAreSnappedAgainByTheServer() throws Exception {
		MvcResult created = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"location\":" + approx("{\"lat\":36.80651,\"lon\":10.18149}") + "}"))
				.andExpect(status().isCreated())
				.andReturn();
		mvc.perform(get("/api/v1/reports/{id}", idOf(created)))
				.andExpect(jsonPath("$.location.lat").value(36.807))
				.andExpect(jsonPath("$.location.lon").value(10.181));
	}

	@Test
	void mapQueriesReturnGeoJsonAndHeatmap() throws Exception {
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"DANGEROUS_DRIVING\",\"location\":" + approx(SFAX_POINT) + "}"))
				.andExpect(status().isCreated());

		mvc.perform(get("/api/v1/reports").param("bbox", "10.6,34.6,10.9,34.9"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.type").value("FeatureCollection"))
				.andExpect(jsonPath("$.features", hasSize(greaterThanOrEqualTo(1))))
				.andExpect(jsonPath("$.features[0].geometry.type").value("Point"))
				.andExpect(jsonPath("$.features[0].geometry.coordinates[0]").value(10.76))
				.andExpect(jsonPath("$.features[0].geometry.coordinates[1]").value(34.741))
				.andExpect(jsonPath("$.features[0].properties.governorate").value("TN-61"))
				.andExpect(jsonPath("$.features[0].properties.locationMode").value("APPROXIMATE"));

		// type filter excludes everything else (no test files a HARASSMENT report in Sfax)
		mvc.perform(get("/api/v1/reports").param("bbox", "10.6,34.6,10.9,34.9").param("types", "HARASSMENT"))
				.andExpect(jsonPath("$.features", hasSize(0)));

		mvc.perform(get("/api/v1/reports/heatmap").param("bbox", "10.6,34.6,10.9,34.9").param("zoom", "12"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cellSizeDeg").value(360.0 / (4096 * 16)))
				.andExpect(jsonPath("$.cells", hasSize(greaterThanOrEqualTo(1))))
				.andExpect(jsonPath("$.cells[0].count").value(greaterThanOrEqualTo(1)));

		mvc.perform(get("/api/v1/reports").param("bbox", "nonsense"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("bbox.invalid"));
	}

	@Test
	void anAreaReportCanNameJustAGovernorateOrNoPlaceAtAll() throws Exception {
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"location\":" + area("TN-61") + "}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.locationMode").value("AREA"))
				.andExpect(jsonPath("$.governorate.code").value("TN-61"))
				.andExpect(jsonPath("$.governorate.name").value("Sfax"));

		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"location\":" + area("TN-99") + "}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.area.unknown"));

		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.locationMode").doesNotExist())
				.andExpect(jsonPath("$.area").doesNotExist());
	}

	@Test
	void pointOutsideTunisiaIsAcceptedWithoutGovernorate() throws Exception {
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"OTHER\",\"description\":\"at sea\",\"location\":" + approx(SEA_POINT) + "}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.governorate").doesNotExist())
				.andExpect(jsonPath("$.area").doesNotExist());
	}

	@Test
	void validationErrorsAreLocalizedProblemDetails() throws Exception {
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("Accept-Language", "fr")
						.content("{\"incidentType\":\"OTHER\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.otherDescription.required"))
				.andExpect(jsonPath("$.detail").value(startsWith("Merci de décrire")));

		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"NOT_A_TYPE\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.type.unknown"));

		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"SMOKING\",\"occurredAt\":\"2999-01-01T00:00:00Z\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.occurredAt.future"));

		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"location\":{\"mode\":\"EXACT\",\"point\":{\"lat\":999,\"lon\":0}}}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors").isArray());
	}

	@Test
	void plateInArabicScriptAggregatesOntoSameTaxiAsLatin() throws Exception {
		String phone = "plate-" + UUID.randomUUID();
		postFrom(phone, "{\"incidentType\":\"METER_OFF_OVERCHARGE\",\"plate\":\"777 تونس 8888\",\"location\":" + approx(TUNIS_POINT) + "}");
		postFrom(phone, "{\"incidentType\":\"VERBAL_ABUSE\",\"plate\":\"777 TU 8888\",\"taxiNumber\":\"12\"}");
		postFrom(null, "{\"incidentType\":\"VERBAL_ABUSE\",\"plate\":\"777TU8888\"}");

		// three reports, but only one device: answered exactly like a taxi nobody reported (plan §9.12)
		mvc.perform(get("/api/v1/taxis/lookup").param("plate", "777tu8888"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matches", hasSize(0)));

		postFrom("plate-" + UUID.randomUUID(), "{\"incidentType\":\"VERBAL_ABUSE\",\"plate\":\"777 TU 8888\"}");
		mvc.perform(get("/api/v1/taxis/lookup").param("plate", "777tu8888").header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matches", hasSize(1)))
				.andExpect(jsonPath("$.matches[0].plate").value("777TU8888"))
				.andExpect(jsonPath("$.matches[0].taxiNumber").value("12"))
				.andExpect(jsonPath("$.matches[0].governorate.name").value("Tunis"))
				.andExpect(jsonPath("$.matches[0].totalReports").value(4))
				.andExpect(jsonPath("$.matches[0].byIncidentType.METER_OFF_OVERCHARGE").value(1))
				.andExpect(jsonPath("$.matches[0].byIncidentType.VERBAL_ABUSE").value(3))
				.andExpect(jsonPath("$.matches[0].firstReportedAt").exists());
	}

	@Test
	void taxiNumberIsOnlyAnIdentityWithinAGovernorate() throws Exception {
		// no location, no governorate → raw number kept on the report but no taxi aggregate
		postFromTwoDevices("{\"incidentType\":\"SMOKING\",\"taxiNumber\":\"9099\"}");
		mvc.perform(get("/api/v1/taxis/lookup").param("number", "9099"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matches", hasSize(0)));

		// with a Sfax location the number is scoped to TN-61
		postFromTwoDevices("{\"incidentType\":\"SMOKING\",\"taxiNumber\":\"9099\",\"location\":" + approx(SFAX_POINT) + "}");
		mvc.perform(get("/api/v1/taxis/lookup").param("number", "9099"))
				.andExpect(jsonPath("$.matches", hasSize(1)))
				.andExpect(jsonPath("$.matches[0].governorate.code").value("TN-61"));
		mvc.perform(get("/api/v1/taxis/lookup").param("number", "9099").param("governorate", "TN-11"))
				.andExpect(jsonPath("$.matches", hasSize(0)));

		// an AREA report scopes the number too, through the governorate of the picked area
		postFromTwoDevices("{\"incidentType\":\"SMOKING\",\"taxiNumber\":\"9099\",\"location\":" + area("TN-12-51") + "}");
		mvc.perform(get("/api/v1/taxis/lookup").param("number", "9099").param("governorate", "TN-12"))
				.andExpect(jsonPath("$.matches", hasSize(1)));

		mvc.perform(get("/api/v1/taxis/lookup"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("taxi.lookup.criteria"));
	}

	@Test
	void praiseNeedsATaxiAndStaysOffTheIncidentMap() throws Exception {
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"GOOD_DRIVING\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.positive.taxiRequired"));
		// a number alone is not a taxi identity
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{\"incidentType\":\"FAIR_FARE\",\"taxiNumber\":\"77\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("report.positive.taxiRequired"));

		// Kairouan: no other test reports there
		String kairouan = "{\"lat\": 35.6781, \"lon\": 10.0963}";
		postFrom("praise-" + UUID.randomUUID(),
				"{\"incidentType\":\"COURTEOUS\",\"plate\":\"201 TU 3030\",\"location\":" + exact(kairouan) + "}");
		mvc.perform(get("/api/v1/reports").param("bbox", "10.09,35.67,10.10,35.69"))
				.andExpect(jsonPath("$.features", hasSize(0)));
		mvc.perform(get("/api/v1/reports").param("bbox", "10.09,35.67,10.10,35.69").param("types", "COURTEOUS"))
				.andExpect(jsonPath("$.features", hasSize(1)));
	}

	@Test
	void rankingListsTheBestAndWorstVisibleTaxis() throws Exception {
		String good = "3" + (10 + (int) (Math.random() * 89)) + " TU 1" + (100 + (int) (Math.random() * 899));
		String bad = "3" + (10 + (int) (Math.random() * 89)) + " TU 2" + (100 + (int) (Math.random() * 899));
		String mixed = "3" + (10 + (int) (Math.random() * 89)) + " TU 3" + (100 + (int) (Math.random() * 899));
		for (int i = 0; i < 10; i++) {
			postFrom("rank-" + UUID.randomUUID(), "{\"incidentType\":\"GOOD_DRIVING\",\"plate\":\"" + good + "\"}");
			postFrom("rank-" + UUID.randomUUID(), "{\"incidentType\":\"HARASSMENT\",\"plate\":\"" + bad + "\"}");
		}
		for (int i = 0; i < 5; i++) {
			postFrom("rank-" + UUID.randomUUID(), "{\"incidentType\":\"FAIR_FARE\",\"plate\":\"" + mixed + "\"}");
		}
		postFrom("rank-" + UUID.randomUUID(), "{\"incidentType\":\"SMOKING\",\"plate\":\"" + mixed + "\"}");

		String goodPlate = good.replace(" ", "");
		String badPlate = bad.replace(" ", "");
		String mixedPlate = mixed.replace(" ", "");
		mvc.perform(get("/api/v1/taxis/ranking").param("limit", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.best[*].plate", hasItem(goodPlate)))
				.andExpect(jsonPath("$.best[*].plate", hasItem(mixedPlate)))
				.andExpect(jsonPath("$.worst[*].plate", hasItem(badPlate)))
				.andExpect(jsonPath("$.worst[*].plate", not(hasItem(mixedPlate))))
				.andExpect(jsonPath("$.best[*].plate", not(hasItem(badPlate))));

		mvc.perform(get("/api/v1/taxis/lookup").param("plate", mixed))
				.andExpect(jsonPath("$.matches[0].totalReports").value(6))
				.andExpect(jsonPath("$.matches[0].positiveReports").value(5))
				.andExpect(jsonPath("$.matches[0].negativeReports").value(1));

		mvc.perform(get("/api/v1/taxis/ranking"))
				.andExpect(jsonPath("$.best.length()", lessThanOrEqualTo(3)))
				.andExpect(jsonPath("$.worst.length()", lessThanOrEqualTo(3)));
	}

	@Test
	void aVisibleTaxiListsItsProblemsAndPraiseSeparately() throws Exception {
		String plate = "4" + (10 + (int) (Math.random() * 89)) + " TU 5" + (100 + (int) (Math.random() * 899));
		// one device only: below the threshold, so the list is as hidden as the summary
		String first = "list-" + UUID.randomUUID();
		postFrom(first, "{\"incidentType\":\"SMOKING\",\"plate\":\"" + plate + "\",\"location\":" + approx(TUNIS_POINT) + "}");
		String taxiId = taxiIdByPlate(plate);
		mvc.perform(get("/api/v1/taxis/{id}/reports", taxiId)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("taxi.notFound"));
		String smokingId = jdbc.sql("SELECT id::text FROM report WHERE taxi_id = :t::uuid").param("t", taxiId)
				.query(String.class).single();
		// the card does not name a taxi whose page is still hidden
		mvc.perform(get("/api/v1/reports/{id}", smokingId)).andExpect(jsonPath("$.taxi").doesNotExist());

		postFrom("list-" + UUID.randomUUID(), "{\"incidentType\":\"HARASSMENT\",\"plate\":\"" + plate + "\"}");
		postFrom("list-" + UUID.randomUUID(), "{\"incidentType\":\"COURTEOUS\",\"plate\":\"" + plate + "\"}");
		postFrom("list-" + UUID.randomUUID(), "{\"incidentType\":\"FAIR_FARE\",\"plate\":\"" + plate + "\"}");

		mvc.perform(get("/api/v1/reports/{id}", smokingId))
				.andExpect(jsonPath("$.taxi.id").value(taxiId))
				.andExpect(jsonPath("$.taxi.plate").value(plate.replace(" ", "")));
		mvc.perform(get("/api/v1/taxis/{id}/reports", taxiId).header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].taxi.id").value(taxiId))
				.andExpect(jsonPath("$.totalItems").value(4))
				.andExpect(jsonPath("$.items", hasSize(4)))
				// the same public card as GET /reports/{id}: coarse position, no author without an account
				.andExpect(jsonPath("$.items[?(@.incidentType == 'SMOKING')].governorate.name").value(hasItem("Tunis")))
				.andExpect(jsonPath("$.items[?(@.incidentType == 'SMOKING')].location.lat").value(hasItem(36.807)))
				.andExpect(jsonPath("$.items[0].author").doesNotExist());
		mvc.perform(get("/api/v1/taxis/{id}/reports", taxiId).param("polarity", "NEGATIVE"))
				.andExpect(jsonPath("$.totalItems").value(2))
				.andExpect(jsonPath("$.items[*].incidentType", containsInAnyOrder("SMOKING", "HARASSMENT")));
		mvc.perform(get("/api/v1/taxis/{id}/reports", taxiId).param("polarity", "positive").param("size", "1"))
				.andExpect(jsonPath("$.totalItems").value(2))
				.andExpect(jsonPath("$.items", hasSize(1)))
				.andExpect(jsonPath("$.items[0].incidentType", in(List.of("COURTEOUS", "FAIR_FARE"))));
		mvc.perform(get("/api/v1/taxis/{id}/reports", taxiId).param("polarity", "BOTH"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/taxis/{id}/reports", UUID.randomUUID())).andExpect(status().isNotFound());
	}

	/** The taxi id of a plate, read from the database: the lookup hides taxis below the threshold. */
	private String taxiIdByPlate(String plate) {
		return jdbc.sql("SELECT id::text FROM taxi WHERE plate_normalized = :p").param("p", plate.replace(" ", ""))
				.query(String.class).single();
	}

	/** Three published reports from two installs: just enough for the taxi to become visible. */
	private void postFromTwoDevices(String json) throws Exception {
		String a = "pair-a-" + UUID.randomUUID();
		postFrom(a, json);
		postFrom("pair-b-" + UUID.randomUUID(), json);
		postFrom(a, json);
	}

	private void postFrom(String installId, String json) throws Exception {
		var request = post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
				.header("X-Client-Platform", "android")
				.content(json);
		if (installId != null) {
			request.header("X-Install-Id", installId);
		}
		mvc.perform(request)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PUBLISHED"));
	}

	@Test
	void accountEndpointsRequireAToken() throws Exception {
		mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
	}

	private static String idOf(MvcResult result) throws Exception {
		Matcher m = Pattern.compile("\"id\":\"([0-9a-f-]{36})\"").matcher(result.getResponse().getContentAsString());
		assertThat(m.find()).as("response contains an id").isTrue();
		return m.group(1);
	}
}
