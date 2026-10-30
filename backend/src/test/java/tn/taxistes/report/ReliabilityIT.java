package tn.taxistes.report;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestAccounts;
import tn.taxistes.support.TestAccounts.Citizen;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class ReliabilityIT {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void anIsolatedAnonymousReportIsLowUntilOthersReportTheSameProblem() throws Exception {
		String plate = plate();
		String first = report(anonymous(), plate, "VERBAL_ABUSE");
		reliability(first, "LOW");

		// the same device again does not corroborate itself
		String device = "rel-" + UUID.randomUUID();
		report(from(device), plate, "VERBAL_ABUSE");
		report(from(device), plate, "VERBAL_ABUSE");
		reliability(first, "MEDIUM");

		// another problem on the same taxi does not count
		report(anonymous(), plate, "SMOKING");
		reliability(first, "MEDIUM");

		report(anonymous(), plate, "VERBAL_ABUSE");
		report(anonymous(), plate, "VERBAL_ABUSE");
		reliability(first, "HIGH");

		mvc.perform(get("/api/v1/taxis/lookup").param("plate", plate))
				.andExpect(jsonPath("$.matches[0].reliability.high").isNumber())
				.andExpect(jsonPath("$.matches[0].weightedPositiveShare").value(0.0));
	}

	@Test
	void aVerifiedEmailAndAnIdentityDocumentRaiseTheReportersReports() throws Exception {
		Citizen citizen = TestAccounts.register(mvc);
		String id = report(post("/api/v1/reports").header("Authorization", citizen.bearer()), plate(), "DANGEROUS_DRIVING");
		reliability(id, "LOW");

		// the e-mail is stored only once its code is confirmed (see AccountApiIT): set it directly here
		setEmailHash(citizen, "test-" + UUID.randomUUID());
		reliability(id, "MEDIUM");
		// the fake hash has no encrypted address for /me to show: take it away while the account is used below
		setEmailHash(citizen, null);
		reliability(id, "LOW");

		mvc.perform(post("/api/v1/me/identity-document").header("Authorization", citizen.bearer())
						.contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"CIN\",\"number\":\"123 4567\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("identity.document.invalid"));
		String cin = String.valueOf(10_000_000 + (int) (Math.random() * 89_999_999));
		mvc.perform(post("/api/v1/me/identity-document").header("Authorization", citizen.bearer())
						.contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"CIN\",\"number\":\"" + cin + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.identityDocument.type").value("CIN"))
				.andExpect(jsonPath("$.identityDocument.number").doesNotExist());
		mvc.perform(get("/api/v1/me/reports").header("Authorization", citizen.bearer()))
				.andExpect(jsonPath("$.items[0].reliability").value("MEDIUM"));

		// one document backs one account, and the number is never stored in clear
		Citizen other = TestAccounts.register(mvc);
		mvc.perform(post("/api/v1/me/identity-document").header("Authorization", other.bearer())
						.contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"CIN\",\"number\":\"" + cin + "\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("identity.document.taken"));
		assertNoClearNumber(cin);

		// e-mail + document: two points, still MEDIUM; one corroborating report makes it HIGH
		setEmailHash(citizen, "test-" + UUID.randomUUID());
		reliability(id, "MEDIUM");
		report(anonymous(), plateOf(id), "DANGEROUS_DRIVING");
		reliability(id, "HIGH");
	}

	private void setEmailHash(Citizen citizen, String hash) {
		jdbc.sql("""
				INSERT INTO user_recovery (user_id, email_hash) VALUES (:u::uuid, :h)
				ON CONFLICT (user_id) DO UPDATE SET email_hash = :h
				""").param("u", citizen.userId()).param("h", hash).update();
	}

	private void assertNoClearNumber(String cin) {
		long clear = jdbc.sql("SELECT count(*) FROM user_identity_document WHERE doc_hash LIKE :n")
				.param("n", "%" + cin + "%").query(Long.class).single();
		org.assertj.core.api.Assertions.assertThat(clear).isZero();
	}

	private String plateOf(String reportId) {
		return jdbc.sql("SELECT t.plate_normalized FROM report r JOIN taxi t ON t.id = r.taxi_id WHERE r.id = :id::uuid")
				.param("id", reportId).query(String.class).single();
	}

	private void reliability(String reportId, String level) throws Exception {
		mvc.perform(get("/api/v1/reports/{id}", reportId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reliability").value(level));
	}

	private static MockHttpServletRequestBuilder anonymous() {
		return from("rel-" + UUID.randomUUID());
	}

	private static MockHttpServletRequestBuilder from(String installId) {
		return post("/api/v1/reports").header("X-Install-Id", installId);
	}

	private String report(MockHttpServletRequestBuilder request, String plate, String type) throws Exception {
		String body = mvc.perform(request.contentType(MediaType.APPLICATION_JSON)
						.header("X-Client-Platform", "android")
						.content("{\"incidentType\":\"" + type + "\",\"plate\":\"" + plate + "\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PUBLISHED"))
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	private static String plate() {
		return "5" + (10 + (int) (Math.random() * 89)) + " TU " + (1000 + (int) (Math.random() * 8999));
	}
}
