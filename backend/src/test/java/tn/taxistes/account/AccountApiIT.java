package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestDeviceKey;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import({ TestcontainersConfiguration.class, AccountApiIT.CapturingMailerConfig.class })
class AccountApiIT {

	record SentMail(String to, String code, RecoveryMailer.Purpose purpose) {
	}

	/** Stands in for SMTP and keeps every code it was asked to send. */
	@TestConfiguration(proxyBeanMethods = false)
	static class CapturingMailerConfig {

		static final List<SentMail> SENT = new ArrayList<>();

		@Bean
		@Primary
		RecoveryMailer capturingMailer() {
			return new RecoveryMailer() {
				@Override
				public boolean available() {
					return true;
				}

				@Override
				public void send(String to, String code, Purpose purpose, Locale locale) {
					SENT.add(new SentMail(to, code, purpose));
				}
			};
		}
	}

	/** What a client keeps after signing up. */
	record Session(String userId, String deviceId, String recoveryCode, String accessToken, String refreshToken) {
	}

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void clearMail() {
		CapturingMailerConfig.SENT.clear();
	}

	@Test
	void registerThenUseTheAccount() throws Exception {
		TestDeviceKey phone = new TestDeviceKey();
		String challenge = challenge();

		String body = mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON)
						.header("Accept-Language", "fr")
						.content(registerJson(phone, challenge, phone.signRaw(challenge), "ANDROID")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.recoveryCode").value(matchesPattern("[0-9A-Z]{5}(-[0-9A-Z]{5}){3}")))
				.andExpect(jsonPath("$.pseudonym").value(matchesPattern("\\p{L}+_\\p{L}+_\\d+")))
				.andReturn().getResponse().getContentAsString();
		Session s = session(body);

		// the same challenge cannot be used twice
		mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON)
						.content(registerJson(new TestDeviceKey(), challenge, phone.signRaw(challenge), "ANDROID")))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("auth.challenge.invalid"));

		// profile: locale stored from Accept-Language, pseudonym rendered per request
		mvc.perform(get("/api/v1/me").header("Authorization", bearer(s)).header("Accept-Language", "ar-TN"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(s.userId()))
				.andExpect(jsonPath("$.locale").value("fr"))
				.andExpect(jsonPath("$.recovery.recoveryCode").value(true))
				.andExpect(jsonPath("$.recovery.email").doesNotExist())
				.andExpect(jsonPath("$.pseudonym").value(matchesPattern("\\p{IsArabic}.*_\\d+")));

		String before = JsonPath.read(mvc.perform(get("/api/v1/me").header("Authorization", bearer(s)))
				.andReturn().getResponse().getContentAsString(), "$.pseudonym");
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"locale\":\"ar-TN\",\"regeneratePseudonym\":true}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.locale").value("ar-TN"));
		String after = JsonPath.read(mvc.perform(get("/api/v1/me").header("Authorization", bearer(s)))
				.andReturn().getResponse().getContentAsString(), "$.pseudonym");
		assertThat(after).isNotEqualTo(before);

		// a pseudonym of one's own, shown as typed in every language
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"pseudonym\":\"  Yasmine   de Bizerte \"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pseudonym").value("Yasmine_de_Bizerte"))
				.andExpect(jsonPath("$.customPseudonym").value(true));
		mvc.perform(get("/api/v1/me").header("Authorization", bearer(s)).header("Accept-Language", "ar-TN"))
				.andExpect(jsonPath("$.pseudonym").value("Yasmine_de_Bizerte"));
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"pseudonym\":\"Appelez le 22123456\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("pseudonym.invalid"));
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"pseudonym\":\"Admin Taxistes\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("pseudonym.reserved"));
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"pseudonym\":\"Kahba Sfax\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("pseudonym.offensive"));

		// nobody else can take it, whatever the case
		Session other = register(new TestDeviceKey());
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(other)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"pseudonym\":\"YASMINE DE BIZERTE\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("pseudonym.taken"));

		// blank goes back to the generated one
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"pseudonym\":\"\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pseudonym").value(after))
				.andExpect(jsonPath("$.customPseudonym").value(false));

		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"locale\":\"de\"}"))
				.andExpect(status().isBadRequest());

		// the same key cannot open a second account
		String again = challenge();
		mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON)
						.content(registerJson(phone, again, phone.signRaw(again), "ANDROID")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("auth.key.registered"));
	}

	@Test
	void signedInReportsCanBeListedAndWithdrawn() throws Exception {
		Session s = register(new TestDeviceKey());

		String created = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("Authorization", bearer(s))
						.content("{\"incidentType\":\"VERBAL_ABUSE\",\"plate\":\"55 تونس 1234\","
								+ "\"location\":{\"mode\":\"APPROXIMATE\",\"point\":{\"lat\":36.807,\"lon\":10.181}}}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String reportId = JsonPath.read(created, "$.id");

		mvc.perform(get("/api/v1/me/reports").header("Authorization", bearer(s)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalItems").value(1))
				.andExpect(jsonPath("$.items[0].id").value(reportId))
				.andExpect(jsonPath("$.items[0].plate").value("55 تونس 1234"))
				.andExpect(jsonPath("$.items[0].status").value("PUBLISHED"))
				.andExpect(jsonPath("$.items[0].withdrawable").value(true));

		// someone else cannot see or withdraw it
		Session other = register(new TestDeviceKey());
		mvc.perform(get("/api/v1/me/reports").header("Authorization", bearer(other)))
				.andExpect(jsonPath("$.items", hasSize(0)));
		mvc.perform(delete("/api/v1/me/reports/{id}", reportId).header("Authorization", bearer(other)))
				.andExpect(status().isNotFound());

		mvc.perform(delete("/api/v1/me/reports/{id}", reportId).header("Authorization", bearer(s)))
				.andExpect(status().isNoContent());
		mvc.perform(delete("/api/v1/me/reports/{id}", reportId).header("Authorization", bearer(s)))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/me/reports").header("Authorization", bearer(s)))
				.andExpect(jsonPath("$.items[0].status").value("WITHDRAWN"));
		mvc.perform(get("/api/v1/reports/{id}", reportId)).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/taxis/lookup").param("plate", "55TU1234"))
				.andExpect(jsonPath("$.matches", hasSize(0)));
	}

	@Test
	void reportsCannotBeWithdrawnAfterThirtyDays() throws Exception {
		Session s = register(new TestDeviceKey());
		String created = mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("Authorization", bearer(s))
						.content("{\"incidentType\":\"SMOKING\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String reportId = JsonPath.read(created, "$.id");
		jdbc.sql("UPDATE report SET created_at = now() - interval '31 days' WHERE id = :id::uuid")
				.param("id", reportId).update();

		mvc.perform(get("/api/v1/me/reports").header("Authorization", bearer(s)))
				.andExpect(jsonPath("$.items[0].withdrawable").value(false));
		mvc.perform(delete("/api/v1/me/reports/{id}", reportId).header("Authorization", bearer(s))
						.header("Accept-Language", "fr"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("report.withdraw.expired"))
				.andExpect(jsonPath("$.detail").value(containsString("30 jours")));
	}

	@Test
	void loginAcceptsDerSignaturesAndRejectsReplays() throws Exception {
		TestDeviceKey phone = new TestDeviceKey();
		Session s = register(phone);

		String challenge = challenge();
		mvc.perform(post("/api/v1/auth/device/login").contentType(MediaType.APPLICATION_JSON)
						.content(loginJson(s.deviceId(), challenge, phone.signDer(challenge))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isString())
				.andExpect(jsonPath("$.refreshToken").isString());

		mvc.perform(post("/api/v1/auth/device/login").contentType(MediaType.APPLICATION_JSON)
						.content(loginJson(s.deviceId(), challenge, phone.signDer(challenge))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("auth.challenge.invalid"));

		// a failed attempt also burns the challenge
		String forged = challenge();
		mvc.perform(post("/api/v1/auth/device/login").contentType(MediaType.APPLICATION_JSON)
						.content(loginJson(s.deviceId(), forged, new TestDeviceKey().signRaw(forged))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("auth.failed"));
		mvc.perform(post("/api/v1/auth/device/login").contentType(MediaType.APPLICATION_JSON)
						.content(loginJson(s.deviceId(), forged, phone.signRaw(forged))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("auth.challenge.invalid"));

		mvc.perform(get("/api/v1/me").header("Authorization", "Bearer not-a-jwt"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void refreshTokensRotateAndReuseSignsTheDeviceOut() throws Exception {
		Session s = register(new TestDeviceKey());

		String rotated = mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
						.content(refreshJson(s.refreshToken())))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String next = JsonPath.read(rotated, "$.refreshToken");
		assertThat(next).isNotEqualTo(s.refreshToken());

		// the old token comes back: treat as stolen, kill the whole chain
		mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
						.content(refreshJson(s.refreshToken())))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("auth.refresh.invalid"));
		mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
						.content(refreshJson(next)))
				.andExpect(status().isUnauthorized());

		Session t = register(new TestDeviceKey());
		mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
						.content(refreshJson(t.refreshToken())))
				.andExpect(status().isNoContent());
		mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
						.content(refreshJson(t.refreshToken())))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void recoveryCodeMovesTheAccountAndSignsOtherDevicesOut() throws Exception {
		Session lost = register(new TestDeviceKey());

		TestDeviceKey newPhone = new TestDeviceKey();
		String challenge = challenge();
		String body = mvc.perform(post("/api/v1/auth/recover").contentType(MediaType.APPLICATION_JSON)
						.content(recoverByCodeJson(lost.recoveryCode().toLowerCase(Locale.ROOT).replace("-", " "),
								newPhone, challenge, newPhone.signRaw(challenge))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(lost.userId()))
				.andReturn().getResponse().getContentAsString();
		Session recovered = session(body);
		assertThat(recovered.recoveryCode()).isNotNull().isNotEqualTo(lost.recoveryCode());

		// the lost phone is out at once, even with an unexpired access token
		mvc.perform(get("/api/v1/me").header("Authorization", bearer(lost))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/me").header("Authorization", bearer(recovered))).andExpect(status().isOk());

		// a recovery code works once
		TestDeviceKey thief = new TestDeviceKey();
		String c2 = challenge();
		mvc.perform(post("/api/v1/auth/recover").contentType(MediaType.APPLICATION_JSON)
						.content(recoverByCodeJson(lost.recoveryCode(), thief, c2, thief.signRaw(c2))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("recovery.invalid"));

		// a fresh code from /me replaces the current one
		String fresh = JsonPath.read(mvc.perform(post("/api/v1/me/recovery-code").header("Authorization", bearer(recovered)))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(), "$.recoveryCode");
		String c3 = challenge();
		mvc.perform(post("/api/v1/auth/recover").contentType(MediaType.APPLICATION_JSON)
						.content(recoverByCodeJson(recovered.recoveryCode(), thief, c3, thief.signRaw(c3))))
				.andExpect(status().isBadRequest());
		String c4 = challenge();
		mvc.perform(post("/api/v1/auth/recover").contentType(MediaType.APPLICATION_JSON)
						.content(recoverByCodeJson(fresh, thief, c4, thief.signRaw(c4))))
				.andExpect(status().isOk());
	}

	@Test
	void devicesCanBeListedAndRevoked() throws Exception {
		Session s = register(new TestDeviceKey());

		mvc.perform(get("/api/v1/me/devices").header("Authorization", bearer(s)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.devices", hasSize(1)))
				.andExpect(jsonPath("$.devices[0].id").value(s.deviceId()))
				.andExpect(jsonPath("$.devices[0].platform").value("ANDROID"))
				.andExpect(jsonPath("$.devices[0].current").value(true))
				.andExpect(jsonPath("$.devices[0].lastUsedAt").value(matchesPattern(".*T00:00:00Z")));

		Session stranger = register(new TestDeviceKey());
		mvc.perform(delete("/api/v1/me/devices/{id}", s.deviceId()).header("Authorization", bearer(stranger)))
				.andExpect(status().isNotFound());

		mvc.perform(delete("/api/v1/me/devices/{id}", s.deviceId()).header("Authorization", bearer(s)))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/me").header("Authorization", bearer(s))).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
						.content(refreshJson(s.refreshToken())))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void recoveryEmailIsVerifiedStoredEncryptedAndUsableWithoutRevealingAccounts() throws Exception {
		Session s = register(new TestDeviceKey());
		String email = "Reporter-" + s.userId().substring(0, 8) + "@Example.tn";

		mvc.perform(post("/api/v1/me/recovery/email").header("Authorization", bearer(s))
						.contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
				.andExpect(status().isAccepted());
		SentMail verify = CapturingMailerConfig.SENT.getLast();
		assertThat(verify.purpose()).isEqualTo(RecoveryMailer.Purpose.VERIFY);
		assertThat(verify.to()).isEqualTo(email.toLowerCase(Locale.ROOT));

		mvc.perform(post("/api/v1/me/recovery/email/confirm").header("Authorization", bearer(s))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\",\"code\":\"00000000\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("recovery.invalid"));
		mvc.perform(post("/api/v1/me/recovery/email/confirm").header("Authorization", bearer(s))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\",\"code\":\"" + verify.code() + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.recovery.email").value("r***@example.tn"));

		// unknown address: same answer, nothing sent
		int sentBefore = CapturingMailerConfig.SENT.size();
		mvc.perform(post("/api/v1/auth/recover/email").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"nobody@example.tn\"}"))
				.andExpect(status().isAccepted());
		assertThat(CapturingMailerConfig.SENT).hasSize(sentBefore);

		mvc.perform(post("/api/v1/auth/recover/email").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\"}"))
				.andExpect(status().isAccepted());
		SentMail recover = CapturingMailerConfig.SENT.getLast();
		assertThat(recover.purpose()).isEqualTo(RecoveryMailer.Purpose.RECOVER);

		TestDeviceKey newPhone = new TestDeviceKey();
		String challenge = challenge();
		mvc.perform(post("/api/v1/auth/recover").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\",\"emailCode\":\"" + recover.code() + "\","
								+ "\"platform\":\"IOS\",\"key\":" + keyJson(newPhone, challenge, newPhone.signRaw(challenge)) + "}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(s.userId()))
				.andExpect(jsonPath("$.recoveryCode").doesNotExist());

		// both methods at once is a client bug
		String c2 = challenge();
		mvc.perform(post("/api/v1/auth/recover").contentType(MediaType.APPLICATION_JSON)
						.content("{\"recoveryCode\":\"X\",\"email\":\"a@b.tn\",\"emailCode\":\"1\",\"platform\":\"IOS\","
								+ "\"key\":" + keyJson(newPhone, c2, newPhone.signRaw(c2)) + "}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("recovery.method"));
	}

	@Test
	void erasureRemovesTheAccountButKeepsPublishedReportsUnlinked() throws Exception {
		Session s = register(new TestDeviceKey());
		String reportId = JsonPath.read(mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("Authorization", bearer(s)).header("X-Install-Id", "erased-install")
						.content("{\"incidentType\":\"SMOKING\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.id");

		// the public card names the author by their pseudonym, in the reader's language
		String frName = JsonPath.read(mvc.perform(get("/api/v1/me").header("Authorization", bearer(s))
				.header("Accept-Language", "fr")).andReturn().getResponse().getContentAsString(), "$.pseudonym");
		mvc.perform(get("/api/v1/reports/{id}", reportId).header("Accept-Language", "fr"))
				.andExpect(jsonPath("$.author").value(frName));
		mvc.perform(patch("/api/v1/me").header("Authorization", bearer(s)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"pseudonym\":\"Rayek_de_Sousse\"}"))
				.andExpect(status().isOk());
		mvc.perform(get("/api/v1/reports/{id}", reportId).header("Accept-Language", "ar-TN"))
				.andExpect(jsonPath("$.author").value("Rayek_de_Sousse"));

		assertThat(jdbc.sql("SELECT anon_install_hash IS NOT NULL FROM report WHERE id = ?::uuid")
				.param(reportId).query(Boolean.class).single()).isTrue();
		mvc.perform(delete("/api/v1/me").header("Authorization", bearer(s))).andExpect(status().isNoContent());

		mvc.perform(get("/api/v1/me").header("Authorization", bearer(s))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/reports/{id}", reportId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.author").doesNotExist());
		// nothing left to tie the old account's reports together: no user, no install hash
		assertThat(jdbc.sql("SELECT reporter_user_id IS NULL AND anon_install_hash IS NULL FROM report WHERE id = ?::uuid")
				.param(reportId).query(Boolean.class).single()).isTrue();

		// with withdrawReports the reports leave the map too
		Session t = register(new TestDeviceKey());
		String second = JsonPath.read(mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.header("Authorization", bearer(t)).content("{\"incidentType\":\"SMOKING\"}"))
				.andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(delete("/api/v1/me").param("withdrawReports", "true").header("Authorization", bearer(t)))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/reports/{id}", second)).andExpect(status().isNotFound());
	}

	@Test
	void malformedKeysAreRejected() throws Exception {
		String challenge = challenge();
		mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON)
						.header("Accept-Language", "fr")
						.content("{\"platform\":\"WEB\",\"key\":{\"publicKeyJwk\":\"{\\\"kty\\\":\\\"RSA\\\"}\","
								+ "\"challenge\":\"" + challenge + "\",\"signature\":\"AAAA\"}}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("auth.key.invalid"))
				.andExpect(jsonPath("$.detail").value(matchesPattern("La clé de l'appareil.*")));
	}

	// --- helpers -----------------------------------------------------------------------

	private String challenge() throws Exception {
		return JsonPath.read(mvc.perform(post("/api/v1/auth/challenge"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(), "$.challenge");
	}

	private Session register(TestDeviceKey key) throws Exception {
		String challenge = challenge();
		ResultActions result = mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON)
						.content(registerJson(key, challenge, key.signRaw(challenge), "ANDROID")))
				.andExpect(status().isCreated());
		return session(result.andReturn().getResponse().getContentAsString());
	}

	private static Session session(String json) {
		return new Session(JsonPath.read(json, "$.userId"), JsonPath.read(json, "$.deviceId"),
				JsonPath.read(json, "$.recoveryCode"), JsonPath.read(json, "$.accessToken"),
				JsonPath.read(json, "$.refreshToken"));
	}

	private static String bearer(Session s) {
		return "Bearer " + s.accessToken();
	}

	private static String keyJson(TestDeviceKey key, String challenge, String signature) {
		return "{\"publicKeyJwk\":" + quote(key.publicJwk()) + ",\"challenge\":\"" + challenge
				+ "\",\"signature\":\"" + signature + "\"}";
	}

	private static String registerJson(TestDeviceKey key, String challenge, String signature, String platform) {
		return "{\"platform\":\"" + platform + "\",\"key\":" + keyJson(key, challenge, signature) + "}";
	}

	private static String loginJson(String deviceId, String challenge, String signature) {
		return "{\"deviceId\":\"" + deviceId + "\",\"challenge\":\"" + challenge + "\",\"signature\":\"" + signature + "\"}";
	}

	private static String refreshJson(String token) {
		return "{\"refreshToken\":\"" + token + "\"}";
	}

	private static String recoverByCodeJson(String code, TestDeviceKey key, String challenge, String signature) {
		return "{\"recoveryCode\":\"" + code + "\",\"platform\":\"ANDROID\",\"key\":" + keyJson(key, challenge, signature) + "}";
	}

	private static String quote(String raw) {
		return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}
}
