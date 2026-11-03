package tn.taxistes.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.taxistes.evidence.MediaFixtures.contains;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import tn.taxistes.moderation.StaffRole;
import tn.taxistes.moderation.TestStaff;
import tn.taxistes.moderation.TestStaff.Staff;
import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestAccounts;
import tn.taxistes.support.TestAccounts.Citizen;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class EvidenceApiIT {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationContext context;

	@Autowired
	EvidenceService evidence;

	@Value("${taxistes.evidence.local-dir}")
	Path storeDir;

	Staff moderator;
	Staff verified;

	record NewReport(String id, String token) {
	}

	@BeforeEach
	void staff() throws Exception {
		evidence.requireReview(true); // the production setting; one test turns it off
		Object service = context.getBean(TestStaff.serviceType());
		moderator = TestStaff.create(mvc, service, StaffRole.MODERATOR, null);
		verified = TestStaff.create(mvc, service, StaffRole.VERIFIED, "Ministère du Transport");
	}

	@Test
	void onlyAppReportsGetAnUploadRight() throws Exception {
		NewReport app = report("ANDROID", null);
		assertThat(app.token()).isNotBlank();

		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON).header("X-Client-Platform", "WEB")
						.content(reportJson(plate())))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.evidenceUpload").doesNotExist());
	}

	@Test
	void anUploadedPhotoIsCleanedEncryptedAndReviewedBeforeVerifiedProfilesSeeIt() throws Exception {
		Citizen author = TestAccounts.register(mvc);
		NewReport report = report("IOS", author);
		byte[] photo = MediaFixtures.jpegWithExif();

		String uploaded = mvc.perform(upload(report, "image/jpeg", photo))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.kind").value("PHOTO"))
				.andExpect(jsonPath("$.mediaType").value("image/jpeg"))
				.andExpect(jsonPath("$.remaining").value(2))
				.andReturn().getResponse().getContentAsString();
		String evidenceId = JsonPath.read(uploaded, "$.id");

		// the store only holds ciphertext
		byte[] stored = Files.readAllBytes(storeDir.resolve(storageKey(evidenceId)));
		assertThat(contains(stored, "Galaxy S25")).isFalse();
		assertThat(contains(stored, "JFIF")).isFalse();

		// the author sees a count, nothing more
		mvc.perform(get("/api/v1/me/reports").header("Authorization", author.bearer()))
				.andExpect(jsonPath("$.items[0].evidenceCount").value(1));

		// pending: moderators only
		mvc.perform(get("/api/v1/admin/reports").param("queue", "EVIDENCE").param("size", "100")
						.header("Authorization", moderator.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].id", hasItem(report.id())));
		mvc.perform(get("/api/v1/admin/reports/{id}", report.id()).header("Authorization", moderator.bearer()))
				.andExpect(jsonPath("$.evidence[0].id").value(evidenceId))
				.andExpect(jsonPath("$.evidence[0].status").value("PENDING"))
				.andExpect(jsonPath("$.evidence[0].sha256").value(sha256(photo)))
				.andExpect(jsonPath("$.evidence[0].metadata.device").value("Samsung Galaxy S25"))
				.andExpect(jsonPath("$.evidence[0].metadata.latitude").value(org.hamcrest.Matchers.closeTo(36.8065, 1e-4)));
		byte[] seen = mvc.perform(get("/api/v1/admin/evidence/{id}/content", evidenceId)
						.header("Authorization", moderator.bearer()))
				.andExpect(status().isOk())
				.andExpect(header().string("Content-Type", "image/jpeg"))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
				.andReturn().getResponse().getContentAsByteArray();
		assertThat(seen).as("kept exactly as sent, metadata included").isEqualTo(photo);

		mvc.perform(get("/api/v1/admin/evidence/{id}/content", evidenceId).header("Authorization", verified.bearer()))
				.andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/admin/evidence/reports/{id}", report.id()).header("Authorization", verified.bearer()))
				.andExpect(status().isNotFound());

		// a verified profile cannot review, nor see the moderation queue
		mvc.perform(post("/api/v1/admin/evidence/{id}/accept", evidenceId).header("Authorization", verified.bearer()))
				.andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/admin/reports").header("Authorization", verified.bearer()))
				.andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/admin/me").header("Authorization", verified.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("VERIFIED"))
				.andExpect(jsonPath("$.organisation").value("Ministère du Transport"));

		mvc.perform(post("/api/v1/admin/evidence/{id}/accept", evidenceId).header("Authorization", moderator.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ACCEPTED"));

		mvc.perform(get("/api/v1/admin/evidence/reports").param("size", "100").header("Authorization", verified.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].id", hasItem(report.id())));
		mvc.perform(get("/api/v1/admin/evidence/reports/{id}", report.id()).header("Authorization", verified.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.evidence[0].id").value(evidenceId))
				.andExpect(jsonPath("$.evidence[0].metadata.takenAt").value(org.hamcrest.Matchers.startsWith("2026:11:03")))
				.andExpect(jsonPath("$.point").doesNotExist());
		mvc.perform(get("/api/v1/admin/evidence/{id}/content", evidenceId).header("Authorization", verified.bearer()))
				.andExpect(status().isOk());

		// every opening is logged, with who opened it
		long opened = jdbc.sql("SELECT count(*) FROM evidence_access WHERE evidence_id = :id")
				.param("id", UUID.fromString(evidenceId)).query(Long.class).single();
		assertThat(opened).isEqualTo(2);
		Staff admin = TestStaff.create(mvc, context.getBean(TestStaff.serviceType()), StaffRole.ADMIN, null);
		mvc.perform(get("/api/v1/admin/evidence/access-log").header("Authorization", admin.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].organisation", hasItem("Ministère du Transport")));
		mvc.perform(get("/api/v1/admin/evidence/access-log").header("Authorization", moderator.bearer()))
				.andExpect(status().isForbidden());

		// hidden report: verified profiles lose access
		mvc.perform(post("/api/v1/admin/reports/{id}/actions", report.id()).header("Authorization", moderator.bearer())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"action\":\"HIDE\",\"expectedStatus\":\"PUBLISHED\"}"))
				.andExpect(status().isOk());
		mvc.perform(get("/api/v1/admin/evidence/{id}/content", evidenceId).header("Authorization", verified.bearer()))
				.andExpect(status().isNotFound());
	}

	@Test
	void withoutReviewAFileIsVisibleToVerifiedProfilesAtOnce() throws Exception {
		evidence.requireReview(false);
		NewReport report = report("ANDROID", null);

		// declared HEIC, the bytes are a JPEG: still a photo, stored with the type the bytes show
		String uploaded = mvc.perform(upload(report, "image/heic", MediaFixtures.jpegWithExif()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.mediaType").value("image/jpeg"))
				.andReturn().getResponse().getContentAsString();

		mvc.perform(get("/api/v1/admin/evidence/{id}/content", (String) JsonPath.read(uploaded, "$.id"))
						.header("Authorization", verified.bearer()))
				.andExpect(status().isOk());
	}

	@Test
	void uploadsNeedTheRightTokenAndStayWithinTheLimits() throws Exception {
		NewReport report = report("ANDROID", null);
		byte[] photo = MediaFixtures.jpegWithExif();

		mvc.perform(upload(new NewReport(report.id(), null), "image/jpeg", photo))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("evidence.token.invalid"));
		mvc.perform(upload(new NewReport(report.id(), "not-the-token"), "image/jpeg", photo))
				.andExpect(status().isForbidden());
		NewReport other = report("ANDROID", null);
		mvc.perform(upload(new NewReport(report.id(), other.token()), "image/jpeg", photo))
				.andExpect(status().isForbidden());

		// the type comes from the bytes
		mvc.perform(upload(report, "video/mp4", photo))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.code").value("evidence.type.unsupported"));
		mvc.perform(upload(report, "text/html", "<script>".getBytes()))
				.andExpect(status().isUnsupportedMediaType());
		mvc.perform(upload(report, "application/pdf", MediaFixtures.pdf(true)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("evidence.file.invalid"));
		mvc.perform(upload(report, "video/mp4", MediaFixtures.mp4(45_000)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("evidence.video.tooLong"));
		mvc.perform(upload(report, "image/jpeg", new byte[5 * 1024 * 1024 + 1]))
				.andExpect(status().isContentTooLarge())
				.andExpect(jsonPath("$.code").value("evidence.tooLarge"));

		mvc.perform(upload(report, "video/mp4", MediaFixtures.mp4(29_000))).andExpect(status().isCreated())
				.andExpect(jsonPath("$.durationMs").value(29_000));
		mvc.perform(upload(report, "application/pdf", MediaFixtures.pdf(false))).andExpect(status().isCreated());
		mvc.perform(upload(report, "image/png", MediaFixtures.pngWithText())).andExpect(status().isCreated())
				.andExpect(jsonPath("$.remaining").value(0));
		mvc.perform(upload(report, "image/jpeg", photo))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("evidence.limit"));

		jdbc.sql("UPDATE evidence_upload SET expires_at = now() - interval '1 minute' WHERE report_id = :id")
				.param("id", UUID.fromString(other.id())).update();
		mvc.perform(upload(other, "image/jpeg", photo))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("evidence.token.expired"));
	}

	@Test
	void rejectedAndWithdrawnFilesAreDeletedFromTheStore() throws Exception {
		Citizen author = TestAccounts.register(mvc);
		NewReport report = report("ANDROID", author);
		String rejected = JsonPath.read(mvc.perform(upload(report, "image/jpeg", MediaFixtures.jpegWithExif()))
				.andReturn().getResponse().getContentAsString(), "$.id");
		String kept = JsonPath.read(mvc.perform(upload(report, "image/png", MediaFixtures.pngWithText()))
				.andReturn().getResponse().getContentAsString(), "$.id");
		String rejectedKey = storageKey(rejected);
		String keptKey = storageKey(kept);

		mvc.perform(post("/api/v1/admin/evidence/{id}/reject", rejected).header("Authorization", moderator.bearer())
						.contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"shows another passenger\"}"))
				.andExpect(status().isNoContent());
		assertThat(Files.exists(storeDir.resolve(rejectedKey))).isFalse();
		mvc.perform(get("/api/v1/admin/reports/{id}", report.id()).header("Authorization", moderator.bearer()))
				.andExpect(jsonPath("$.evidence[*].id", not(hasItem(rejected))))
				.andExpect(jsonPath("$.history[*].action", hasItem("EVIDENCE_REJECTED")));

		mvc.perform(delete("/api/v1/me/reports/{id}", report.id()).header("Authorization", author.bearer()))
				.andExpect(status().is2xxSuccessful());
		mvc.perform(get("/api/v1/admin/evidence/{id}/content", kept).header("Authorization", moderator.bearer()))
				.andExpect(status().isNotFound());
		evidence.cleanup();
		assertThat(Files.exists(storeDir.resolve(keptKey))).isFalse();
		assertThat(jdbc.sql("SELECT count(*) FROM evidence WHERE id = :id").param("id", UUID.fromString(kept))
				.query(Long.class).single()).isZero();
	}

	@Test
	void aVerifiedProfileNeedsItsOrganisation() throws Exception {
		Staff admin = TestStaff.create(mvc, context.getBean(TestStaff.serviceType()), StaffRole.ADMIN, null);
		mvc.perform(post("/api/v1/admin/staff").header("Authorization", admin.bearer())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"v-" + UUID.randomUUID() + "@avocat.tn\",\"role\":\"VERIFIED\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("staff.organisation.required"));
		mvc.perform(post("/api/v1/admin/staff").header("Authorization", admin.bearer())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"v-" + UUID.randomUUID() + "@avocat.tn\",\"role\":\"VERIFIED\","
								+ "\"organisation\":\"Cabinet Ben Salah\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.staff.organisation").value("Cabinet Ben Salah"));
	}

	// --- helpers -------------------------------------------------------------------------

	private NewReport report(String platform, Citizen author) throws Exception {
		MockHttpServletRequestBuilder request = post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
				.header("X-Client-Platform", platform).content(reportJson(plate()));
		if (author != null) {
			request = request.header("Authorization", author.bearer());
		}
		String body = mvc.perform(request)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PUBLISHED"))
				.andExpect(jsonPath("$.evidenceUpload.maxFiles").value(3))
				.andReturn().getResponse().getContentAsString();
		return new NewReport(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.evidenceUpload.token"));
	}

	private static MockHttpServletRequestBuilder upload(NewReport report, String type, byte[] bytes) {
		MockHttpServletRequestBuilder request = post("/api/v1/reports/{id}/evidence", report.id())
				.contentType(type).content(bytes);
		return report.token() == null ? request : request.header("X-Evidence-Token", report.token());
	}

	private static String sha256(byte[] bytes) throws Exception {
		return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
	}

	private String storageKey(String evidenceId) {
		return jdbc.sql("SELECT storage_key FROM evidence WHERE id = :id").param("id", UUID.fromString(evidenceId))
				.query(String.class).single();
	}

	private static String reportJson(String plate) {
		return "{\"incidentType\":\"OTHER\",\"description\":\"Il a refusé de mettre le compteur\",\"plate\":\"" + plate
				+ "\",\"location\":{\"mode\":\"APPROXIMATE\",\"point\":{\"lat\":36.806,\"lon\":10.181}}}";
	}

	private static String plate() {
		ThreadLocalRandom r = ThreadLocalRandom.current();
		return r.nextInt(100, 250) + " TU " + r.nextInt(1000, 9999);
	}
}
