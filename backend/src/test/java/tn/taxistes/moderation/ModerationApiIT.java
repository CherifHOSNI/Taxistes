package tn.taxistes.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import tn.taxistes.moderation.ModerationDtos.StaffSetupLink;
import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestAccounts;
import tn.taxistes.support.TestAccounts.Citizen;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class ModerationApiIT {

	static final String PASSWORD = "correct horse battery staple";

	@Autowired
	MockMvc mvc;

	@Autowired
	StaffAuthService staffService;

	@Autowired
	JdbcClient jdbc;

	record Staff(String id, String email, byte[] secret, String token) {

		String bearer() {
			return "Bearer " + token;
		}
	}

	// --- staff accounts ------------------------------------------------------------------

	@Test
	void aSetupLinkWorksOnceAndSignInNeedsPasswordAndCode() throws Exception {
		StaffSetupLink link = staffService.create(uniqueEmail(), StaffRole.MODERATOR);
		String enrolment = mvc.perform(post("/api/v1/admin/auth/setup/start").contentType(MediaType.APPLICATION_JSON)
						.content(tokenJson(link.setupToken())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.otpauthUri", startsWith("otpauth://totp/Taxistes")))
				.andReturn().getResponse().getContentAsString();
		byte[] secret = base32(JsonPath.read(enrolment, "$.secret"));

		mvc.perform(completeSetup(link.setupToken(), PASSWORD, "000000"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("staff.totp.invalid"));
		mvc.perform(completeSetup(link.setupToken(), "short", currentCode(secret)))
				.andExpect(status().isBadRequest());
		mvc.perform(completeSetup(link.setupToken(), PASSWORD, currentCode(secret)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.staff.role").value("MODERATOR"))
				.andExpect(jsonPath("$.staff.setUp").value(true));
		mvc.perform(post("/api/v1/admin/auth/setup/start").contentType(MediaType.APPLICATION_JSON)
						.content(tokenJson(link.setupToken())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("staff.setup.invalid"));

		String email = link.staff().email();
		mvc.perform(login(email, "wrong password!", nextCode(secret))).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("staff.login.invalid"));
		mvc.perform(login(email, PASSWORD, "123456")).andExpect(status().isUnauthorized());
		mvc.perform(login("nobody@taxistes.tn", PASSWORD, nextCode(secret))).andExpect(status().isUnauthorized());

		String code = nextCode(secret);
		mvc.perform(login(email.toUpperCase(), PASSWORD, code)).andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());
		// a code works once
		mvc.perform(login(email, PASSWORD, code)).andExpect(status().isUnauthorized());
	}

	@Test
	void repeatedFailuresLockTheAccount() throws Exception {
		Staff s = newStaff(StaffRole.MODERATOR);
		for (int i = 0; i < 5; i++) {
			mvc.perform(login(s.email(), "wrong password " + i, "000000")).andExpect(status().isUnauthorized());
		}
		allowCodeReuse(s);
		mvc.perform(login(s.email(), PASSWORD, currentCode(s.secret()))).andExpect(status().isUnauthorized());
	}

	@Test
	void staffAndCitizenTokensDoNotCross() throws Exception {
		Staff s = newStaff(StaffRole.ADMIN);
		Citizen citizen = TestAccounts.register(mvc);

		mvc.perform(get("/api/v1/admin/reports")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/admin/reports").header("Authorization", citizen.bearer()))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/me").header("Authorization", s.bearer())).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/admin/me").header("Authorization", s.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(s.email()));
	}

	@Test
	void onlyAdministratorsManageStaff() throws Exception {
		Staff admin = newStaff(StaffRole.ADMIN);
		Staff moderator = newStaff(StaffRole.MODERATOR);

		mvc.perform(get("/api/v1/admin/staff").header("Authorization", moderator.bearer()))
				.andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/admin/staff").header("Authorization", admin.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].email", hasItem(moderator.email())));

		String email = uniqueEmail();
		mvc.perform(post("/api/v1/admin/staff").header("Authorization", admin.bearer())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\",\"role\":\"MODERATOR\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.setupToken").isNotEmpty())
				.andExpect(jsonPath("$.staff.setUp").value(false));
		mvc.perform(post("/api/v1/admin/staff").header("Authorization", admin.bearer())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\",\"role\":\"ADMIN\"}"))
				.andExpect(status().isConflict());

		mvc.perform(post("/api/v1/admin/staff/{id}/disable", admin.id()).header("Authorization", admin.bearer()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("staff.self"));
		mvc.perform(post("/api/v1/admin/staff/{id}/disable", moderator.id()).header("Authorization", admin.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.disabled").value(true));
		// at once, not when the token expires
		mvc.perform(get("/api/v1/admin/reports").header("Authorization", moderator.bearer()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void signingOutRevokesTheToken() throws Exception {
		Staff s = newStaff(StaffRole.MODERATOR);
		mvc.perform(post("/api/v1/admin/auth/logout").header("Authorization", s.bearer()))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/admin/stats").header("Authorization", s.bearer()))
				.andExpect(status().isUnauthorized());
	}

	// --- moderation ----------------------------------------------------------------------

	@Test
	void webReportsWaitForAModerator() throws Exception {
		Staff mod = newStaff(StaffRole.MODERATOR);
		String plate = plate();
		String id = createReport("WEB", "{\"incidentType\":\"OTHER\",\"description\":\"Il a refusé et m'a insulté\","
				+ "\"plate\":\"" + plate + "\",\"location\":{\"mode\":\"EXACT\",\"point\":{\"lat\":36.80651,\"lon\":10.18149}}}",
				"PENDING");
		mvc.perform(get("/api/v1/reports/{id}", id)).andExpect(status().isNotFound());
		assertThat(reportCount(id)).isEqualTo(1);

		mvc.perform(get("/api/v1/admin/reports").param("queue", "PENDING").param("platform", "WEB")
						.param("size", "100").header("Authorization", mod.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].id", hasItem(id)));
		mvc.perform(get("/api/v1/admin/reports/{id}", id).header("Authorization", mod.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").value("Il a refusé et m'a insulté"))
				.andExpect(jsonPath("$.rawPlate").value(plate))
				.andExpect(jsonPath("$.point.lat").value(36.80651))
				.andExpect(jsonPath("$.platform").value("WEB"))
				.andExpect(jsonPath("$.attestation").value("NONE"));

		mvc.perform(act(mod, id, "PUBLISH", "PUBLISHED")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("moderation.conflict"));
		mvc.perform(act(mod, id, "PUBLISH", "PENDING")).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PUBLISHED"));
		mvc.perform(get("/api/v1/reports/{id}", id)).andExpect(status().isOk());

		mvc.perform(act(mod, id, "HIDE", "PUBLISHED")).andExpect(status().isOk())
				.andExpect(jsonPath("$.history", hasSize(2)))
				.andExpect(jsonPath("$.history[1].action").value("HIDE"))
				.andExpect(jsonPath("$.history[1].fromStatus").value("PUBLISHED"))
				.andExpect(jsonPath("$.history[1].staffEmail").value(mod.email()));
		mvc.perform(get("/api/v1/reports/{id}", id)).andExpect(status().isNotFound());
		assertThat(reportCount(id)).isZero();

		mvc.perform(act(mod, id, "REMOVE", "HIDDEN")).andExpect(status().isOk());
		// final
		mvc.perform(act(mod, id, "PUBLISH", "REMOVED")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("moderation.action.invalid"));
		mvc.perform(act(mod, id, "AUTO_HIDE", "REMOVED")).andExpect(status().isBadRequest());
	}

	@Test
	void contactDataIsMaskedBeforeStorageAndNamesArePointedOut() throws Exception {
		Staff mod = newStaff(StaffRole.MODERATOR);
		String body = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("X-Client-Platform", "WEB").header("Accept-Language", "fr")
						.content("{\"incidentType\":\"OTHER\",\"description\":\"Le chauffeur Mohamed m'a insulté, "
								+ "rappelez-moi au 98 123 456 ou ali@gmail.com\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.maskedData", containsInAnyOrder("NUMBER", "EMAIL")))
				.andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(body, "$.id");
		String expected = "Le chauffeur Mohamed m'a insulté, rappelez-moi au [numéro] ou [e-mail]";
		mvc.perform(get("/api/v1/admin/reports/{id}", id).header("Authorization", mod.bearer()))
				.andExpect(jsonPath("$.description").value(expected))
				.andExpect(jsonPath("$.nameHints", hasSize(1)))
				.andExpect(jsonPath("$.nameHints[0].start").value(expected.indexOf("Mohamed")))
				.andExpect(jsonPath("$.nameHints[0].end").value(expected.indexOf("Mohamed") + "Mohamed".length()));

		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("X-Client-Platform", "WEB").content("{\"incidentType\":\"SMOKING\"}"))
				.andExpect(jsonPath("$.maskedData", hasSize(0)));

		// flag comments are masked too, in the language of the request
		String published = createReport("ANDROID", "{\"incidentType\":\"VERBAL_ABUSE\"}", "PUBLISHED");
		mvc.perform(post("/api/v1/reports/{id}/flag", published).header("Authorization", TestAccounts.register(mvc).bearer())
						.header("Accept-Language", "ar-TN").contentType(MediaType.APPLICATION_JSON)
						.content("{\"reason\":\"OTHER\",\"comment\":\"هذا صاحبي ٩٨١٢٣٤٥٦\"}"))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/admin/reports/{id}", published).header("Authorization", mod.bearer()))
				.andExpect(jsonPath("$.flags[0].comment").value("هذا صاحبي [نومرو]"));
	}

	@Test
	void enoughFlagsHideAReportUntilAModeratorKeepsIt() throws Exception {
		Staff mod = newStaff(StaffRole.MODERATOR);
		String id = createReport("ANDROID", "{\"incidentType\":\"VERBAL_ABUSE\"}", "PUBLISHED");

		mvc.perform(flag(id, null, "OFFENSIVE")).andExpect(status().isUnauthorized());
		mvc.perform(flag(UUID.randomUUID().toString(), TestAccounts.register(mvc), "SPAM"))
				.andExpect(status().isNotFound());

		Citizen first = TestAccounts.register(mvc);
		mvc.perform(flag(id, first, "PERSONAL_DATA")).andExpect(status().isNoContent());
		mvc.perform(flag(id, first, "OFFENSIVE")).andExpect(status().isNoContent()); // kept once
		mvc.perform(flag(id, TestAccounts.register(mvc), "FALSE_INFORMATION")).andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/reports/{id}", id)).andExpect(status().isOk());
		mvc.perform(flag(id, TestAccounts.register(mvc), "OTHER")).andExpect(status().isNoContent());

		// third distinct account: hidden until reviewed
		mvc.perform(get("/api/v1/reports/{id}", id)).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/admin/reports").param("queue", "FLAGGED").param("size", "100")
						.header("Authorization", mod.bearer()))
				.andExpect(jsonPath("$.items[?(@.id == '" + id + "')].openFlags").value(hasItem(3)));
		mvc.perform(get("/api/v1/admin/reports/{id}", id).header("Authorization", mod.bearer()))
				.andExpect(jsonPath("$.status").value("HIDDEN"))
				.andExpect(jsonPath("$.flags", hasSize(3)))
				.andExpect(jsonPath("$.flags[0].reason").value("PERSONAL_DATA"))
				.andExpect(jsonPath("$.history[0].action").value("AUTO_HIDE"))
				.andExpect(jsonPath("$.history[0].staffEmail").doesNotExist());

		mvc.perform(act(mod, id, "PUBLISH", "HIDDEN")).andExpect(status().isOk())
				.andExpect(jsonPath("$.flags[*].status", hasItem("DISMISSED")));

		// kept by a moderator: new flags queue it again but no longer hide it
		for (int i = 0; i < 3; i++) {
			mvc.perform(flag(id, TestAccounts.register(mvc), "OFFENSIVE")).andExpect(status().isNoContent());
		}
		mvc.perform(get("/api/v1/reports/{id}", id)).andExpect(status().isOk());

		mvc.perform(act(mod, id, "DISMISS_FLAGS", "PUBLISHED")).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PUBLISHED"));
		mvc.perform(act(mod, id, "DISMISS_FLAGS", "PUBLISHED")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/admin/stats").header("Authorization", mod.bearer())).andExpect(status().isOk())
				.andExpect(jsonPath("$.pending").isNumber());
	}

	// --- helpers -------------------------------------------------------------------------

	private Staff newStaff(StaffRole role) throws Exception {
		StaffSetupLink link = staffService.create(uniqueEmail(), role);
		String enrolment = mvc.perform(post("/api/v1/admin/auth/setup/start").contentType(MediaType.APPLICATION_JSON)
						.content(tokenJson(link.setupToken())))
				.andReturn().getResponse().getContentAsString();
		byte[] secret = base32(JsonPath.read(enrolment, "$.secret"));
		String session = mvc.perform(completeSetup(link.setupToken(), PASSWORD, currentCode(secret)))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return new Staff(link.staff().id().toString(), link.staff().email(), secret,
				JsonPath.read(session, "$.accessToken"));
	}

	/** Each code is single use: lets a test sign in again within the same 30 s. */
	private void allowCodeReuse(Staff s) {
		jdbc.sql("UPDATE staff_account SET totp_last_step = NULL WHERE id = :id").param("id", UUID.fromString(s.id()))
				.update();
	}

	private String createReport(String platform, String json, String expectedStatus) throws Exception {
		String body = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("X-Client-Platform", platform).content(json))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value(expectedStatus))
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	private int reportCount(String reportId) {
		return jdbc.sql("SELECT t.report_count FROM taxi t JOIN report r ON r.taxi_id = t.id WHERE r.id = :id")
				.param("id", UUID.fromString(reportId)).query(Integer.class).single();
	}

	private static MockHttpServletRequestBuilder act(Staff s, String reportId, String action, String expected) {
		return post("/api/v1/admin/reports/{id}/actions", reportId).header("Authorization", s.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"action\":\"" + action + "\",\"expectedStatus\":\"" + expected + "\",\"note\":\"test\"}");
	}

	private static MockHttpServletRequestBuilder flag(String reportId, Citizen citizen, String reason) {
		MockHttpServletRequestBuilder request = post("/api/v1/reports/{id}/flag", reportId)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\":\"" + reason + "\",\"comment\":\"see for yourself\"}");
		return citizen == null ? request : request.header("Authorization", citizen.bearer());
	}

	private static MockHttpServletRequestBuilder login(String email, String password, String code) {
		return post("/api/v1/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"code\":\"" + code + "\"}");
	}

	private static MockHttpServletRequestBuilder completeSetup(String token, String password, String code) {
		return post("/api/v1/admin/auth/setup/complete").contentType(MediaType.APPLICATION_JSON)
				.content("{\"token\":\"" + token + "\",\"password\":\"" + password + "\",\"code\":\"" + code + "\"}");
	}

	private static String tokenJson(String token) {
		return "{\"token\":\"" + token + "\"}";
	}

	private static String currentCode(byte[] secret) {
		return Totp.code(secret, Totp.step(Instant.now()));
	}

	/** The next period's code: accepted (clock drift window) and newer than the one used at setup. */
	private static String nextCode(byte[] secret) {
		return Totp.code(secret, Totp.step(Instant.now()) + 1);
	}

	private static String uniqueEmail() {
		return "mod-" + UUID.randomUUID() + "@taxistes.tn";
	}

	private static String plate() {
		ThreadLocalRandom r = ThreadLocalRandom.current();
		return r.nextInt(100, 250) + " TU " + r.nextInt(1000, 9999);
	}

	private static byte[] base32(String text) {
		String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int buffer = 0;
		int bits = 0;
		for (char c : text.toCharArray()) {
			buffer = (buffer << 5) | alphabet.indexOf(c);
			bits += 5;
			if (bits >= 8) {
				out.write((buffer >> (bits - 8)) & 0xFF);
				bits -= 8;
			}
		}
		return out.toByteArray();
	}
}
