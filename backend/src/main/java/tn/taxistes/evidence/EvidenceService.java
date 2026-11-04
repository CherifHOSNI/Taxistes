package tn.taxistes.evidence;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.ObjectMapper;
import tn.taxistes.account.Secrets;
import tn.taxistes.attestation.AttestationResult;
import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.evidence.EvidenceDtos.EvidenceAccessDto;
import tn.taxistes.evidence.EvidenceDtos.EvidenceAccessPage;
import tn.taxistes.evidence.EvidenceDtos.EvidenceDto;
import tn.taxistes.evidence.EvidenceDtos.EvidenceMetadata;
import tn.taxistes.evidence.EvidenceDtos.EvidenceStatus;
import tn.taxistes.evidence.EvidenceDtos.EvidenceUploadGrant;
import tn.taxistes.evidence.EvidenceDtos.EvidenceUploaded;
import tn.taxistes.evidence.EvidenceDtos.VerifiedReportDto;
import tn.taxistes.evidence.EvidenceDtos.VerifiedReportPage;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.moderation.StaffRole;
import tn.taxistes.report.ClientPlatform;
import tn.taxistes.report.Report;
import tn.taxistes.report.ReportRepository;
import tn.taxistes.report.ReportStatus;
import tn.taxistes.taxi.PlateNormalizer;
import tn.taxistes.taxi.TaxiRefDto;

/**
 * Evidence attached to reports (Phase 14). Only the app that sent a report can attach files to it, with the
 * token it received in the response, and only an attested app gets one. Files are cleaned of their metadata,
 * encrypted and stored apart; moderators see all of them, verified profiles only those a moderator accepted,
 * on published reports. Every opening of a file is logged.
 */
@Service
public class EvidenceService {

	private static final Logger log = LoggerFactory.getLogger(EvidenceService.class);

	/** A decrypted file on its way to a staff member. Close the stream. */
	public record Content(UUID id, String mediaType, long size, String filename, InputStream stream) {
	}

	private final JdbcClient jdbc;
	private final TransactionTemplate tx;
	private final EvidenceProcessor processor;
	private final EvidenceCipher cipher;
	private final EvidenceStore store;
	private final ReportRepository reports;
	private final TaxistesProperties props;
	private final TaxistesProperties.Evidence config;
	private final EvidenceAvailability availability;
	private final ObjectMapper json;
	/** From {@code taxistes.evidence.require-review}; a field so tests can flip it. */
	private boolean requireReview;

	EvidenceService(JdbcClient jdbc, TransactionTemplate tx, EvidenceProcessor processor, EvidenceCipher cipher,
			EvidenceStore store, ReportRepository reports, TaxistesProperties props, EvidenceAvailability availability,
			ObjectMapper json) {
		this.availability = availability;
		this.json = json;
		this.requireReview = props.evidence().requireReview();
		this.jdbc = jdbc;
		this.tx = tx;
		this.processor = processor;
		this.cipher = cipher;
		this.store = store;
		this.reports = reports;
		this.props = props;
		this.config = props.evidence();
	}

	// --- upload --------------------------------------------------------------------------

	/**
	 * Called while a report is created: an upload right for genuine apps only (plan §9.10). NONE is only
	 * possible while attestation is not required, i.e. in development, where the apps keep the feature.
	 */
	@Transactional
	public Optional<EvidenceUploadGrant> grantFor(UUID reportId, ClientPlatform platform,
			AttestationResult attestation) {
		boolean app = platform == ClientPlatform.ANDROID || platform == ClientPlatform.IOS;
		if (!availability.enabled() || !app || attestation == null || !(attestation.isApp() || attestation == AttestationResult.NONE)
				|| config.maxFiles() <= 0) {
			return Optional.empty();
		}
		String token = Secrets.token();
		Instant expires = Instant.now().plus(config.uploadWindow());
		jdbc.sql("INSERT INTO evidence_upload (report_id, token_hash, expires_at) VALUES (:id, :hash, :expires)")
				.param("id", reportId)
				.param("hash", Secrets.sha256(token))
				.param("expires", Timestamp.from(expires))
				.update();
		return Optional.of(new EvidenceUploadGrant(token, expires, config.maxFiles(), config.maxPhoto().toBytes(),
				config.maxDocument().toBytes(), config.maxVideo().toBytes(), config.maxVideoDuration().toSeconds()));
	}

	public EvidenceUploaded upload(UUID reportId, String token, String contentType, long contentLength,
			InputStream body) throws IOException {
		requireEnabled();
		EvidenceKind kind = EvidenceKind.ofMediaType(contentType)
				.orElseThrow(() -> new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "evidence.type.unsupported"));
		if (contentLength > processor.limit(kind)) {
			throw processor.tooLarge(); // before reading a byte
		}
		// cheap checks first, so a stranger cannot make us read 30 MB; repeated under the lock below
		requireUploadAllowed(reportId, token, false);
		EvidenceProcessor.Processed file = processor.process(kind, body);
		try {
			return tx.execute(status -> {
				int remaining = requireUploadAllowed(reportId, token, true);
				return store(reportId, file, remaining);
			});
		}
		finally {
			EvidenceProcessor.deleteQuietly(file.dir());
		}
	}

	private void requireEnabled() {
		if (!availability.enabled()) {
			throw ApiException.unavailable("evidence.disabled", 3600);
		}
	}

	void requireReview(boolean required) {
		this.requireReview = required;
	}

	/** Returns the number of files still allowed. {@code lock}: serialise concurrent uploads of one report. */
	private int requireUploadAllowed(UUID reportId, String token, boolean lock) {
		if (token == null || token.isBlank()) {
			throw ApiException.forbidden("evidence.token.invalid");
		}
		var grant = jdbc.sql("SELECT token_hash, expires_at FROM evidence_upload WHERE report_id = :id"
						+ (lock ? " FOR UPDATE" : ""))
				.param("id", reportId)
				.query((rs, n) -> new Object[] { rs.getString("token_hash"), rs.getTimestamp("expires_at").toInstant() })
				.optional()
				.orElseThrow(() -> ApiException.forbidden("evidence.token.invalid"));
		byte[] expected = ((String) grant[0]).getBytes(StandardCharsets.US_ASCII);
		byte[] actual = Secrets.sha256(token.strip()).getBytes(StandardCharsets.US_ASCII);
		if (!MessageDigest.isEqual(expected, actual)) {
			throw ApiException.forbidden("evidence.token.invalid");
		}
		if (((Instant) grant[1]).isBefore(Instant.now())) {
			throw ApiException.forbidden("evidence.token.expired");
		}
		String status = jdbc.sql("SELECT status FROM report WHERE id = :id").param("id", reportId)
				.query(String.class).optional().orElse(null);
		if (!ReportStatus.PENDING.name().equals(status) && !ReportStatus.PUBLISHED.name().equals(status)) {
			throw ApiException.forbidden("evidence.token.invalid");
		}
		int remaining = config.maxFiles() - countFor(reportId);
		if (remaining <= 0) {
			throw ApiException.conflict("evidence.limit", config.maxFiles());
		}
		return remaining;
	}

	private EvidenceUploaded store(UUID reportId, EvidenceProcessor.Processed file, int remaining) {
		UUID id = UUID.randomUUID();
		String key = UUID.randomUUID().toString();
		EvidenceCipher.FileKey fileKey = cipher.newFileKey(id);
		Path encrypted = file.dir().resolve("encrypted");
		try {
			try (InputStream in = Files.newInputStream(file.file()); OutputStream out = Files.newOutputStream(encrypted)) {
				cipher.encrypt(in, out, fileKey.raw(), id);
			}
			store.put(key, encrypted);
		}
		catch (IOException e) {
			log.error("Could not store evidence for report {}", reportId, e);
			throw ApiException.unavailable("evidence.store.unavailable", 60);
		}
		byte[] metadata = file.metadata() == null ? null
				: cipher.sealSmall(json.writeValueAsBytes(file.metadata()), fileKey.raw(), id);
		// without review (development), a file is accepted on arrival: verified profiles see it at once
		jdbc.sql("""
				INSERT INTO evidence (id, report_id, kind, media_type, size_bytes, sha256, metadata_enc, duration_ms,
				                      storage_key, wrapped_key, status, reviewed_at)
				VALUES (:id, :report, :kind, :type, :size, :sha, :metadata, :duration, :key, :wrapped, :status,
				        CASE WHEN :status = 'ACCEPTED' THEN now() END)
				""")
				.param("id", id)
				.param("report", reportId)
				.param("kind", file.kind().name())
				.param("type", file.mediaType())
				.param("size", file.size())
				.param("sha", file.sha256())
				.param("metadata", metadata)
				.param("duration", file.durationMs())
				.param("key", key)
				.param("wrapped", fileKey.wrapped())
				.param("status", (requireReview ? EvidenceStatus.PENDING : EvidenceStatus.ACCEPTED).name())
				.update();
		return new EvidenceUploaded(id, file.kind(), file.mediaType(), file.size(), file.durationMs(), file.sha256(),
				remaining - 1);
	}

	private int countFor(UUID reportId) {
		return jdbc.sql("SELECT count(*) FROM evidence WHERE report_id = :id").param("id", reportId)
				.query(Integer.class).single();
	}

	/** Files attached to each of these reports, any status (for the author's own list). */
	@Transactional(readOnly = true)
	public Map<UUID, Integer> countByReport(Collection<UUID> reportIds) {
		if (reportIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Integer> counts = new HashMap<>();
		jdbc.sql("SELECT report_id, count(*) AS n FROM evidence WHERE report_id IN (:ids) GROUP BY report_id")
				.param("ids", reportIds)
				.query((rs, n) -> counts.put(rs.getObject("report_id", UUID.class), rs.getInt("n")))
				.list();
		return counts;
	}

	// --- moderation ----------------------------------------------------------------------

	/** Every file of a report, for moderators. */
	@Transactional(readOnly = true)
	public List<EvidenceDto> forModeration(UUID reportId) {
		return evidenceOf(List.of(reportId), false, true).getOrDefault(reportId, List.of());
	}

	@Transactional
	public EvidenceDto accept(UUID evidenceId, UUID staffId) {
		Row row = rowForUpdate(evidenceId);
		if (row.status() == EvidenceStatus.PENDING) {
			jdbc.sql("UPDATE evidence SET status = 'ACCEPTED', reviewed_by = :staff, reviewed_at = now() WHERE id = :id")
					.param("staff", staffId).param("id", evidenceId).update();
			logAction(row.reportId(), staffId, "EVIDENCE_ACCEPTED", row.kind().name());
		}
		return forModeration(row.reportId()).stream().filter(e -> e.id().equals(evidenceId)).findFirst().orElseThrow();
	}

	/**
	 * Off-topic, illegal or showing other people: the file is detached at once (nobody can open it any more)
	 * and deleted from the store right after, or by the nightly cleanup if the store is unreachable.
	 */
	public void reject(UUID evidenceId, UUID staffId, String note) {
		String key = tx.execute(status -> {
			Row row = rowForUpdate(evidenceId);
			jdbc.sql("UPDATE evidence SET report_id = NULL WHERE id = :id").param("id", evidenceId).update();
			logAction(row.reportId(), staffId, "EVIDENCE_REJECTED",
					note == null || note.isBlank() ? row.kind().name() : row.kind().name() + " — " + note.strip());
			return row.storageKey();
		});
		deleteStored(evidenceId, key);
	}

	private void logAction(UUID reportId, UUID staffId, String action, String note) {
		String status = jdbc.sql("SELECT status FROM report WHERE id = :id").param("id", reportId)
				.query(String.class).single();
		jdbc.sql("""
				INSERT INTO moderation_action (id, report_id, staff_id, action, from_status, to_status, note)
				VALUES (:id, :report, :staff, :action, :status, :status, :note)
				""")
				.param("id", UUID.randomUUID())
				.param("report", reportId)
				.param("staff", staffId)
				.param("action", action)
				.param("status", status)
				.param("note", note.length() > 500 ? note.substring(0, 500) : note)
				.update();
	}

	private record Row(UUID id, UUID reportId, EvidenceKind kind, String mediaType, long size, EvidenceStatus status,
			String storageKey, byte[] wrappedKey, ReportStatus reportStatus) {
	}

	/** The evidence of a report its author has not withdrawn; 404 otherwise. */
	private Row rowForUpdate(UUID evidenceId) {
		return row(evidenceId, true);
	}

	private Row row(UUID evidenceId, boolean lock) {
		return jdbc.sql("""
				SELECT e.id, e.report_id, e.kind, e.media_type, e.size_bytes, e.status, e.storage_key, e.wrapped_key,
				       r.status AS report_status
				FROM evidence e JOIN report r ON r.id = e.report_id
				WHERE e.id = :id AND r.status <> 'WITHDRAWN'
				""" + (lock ? " FOR UPDATE OF e" : ""))
				.param("id", evidenceId)
				.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("report_id", UUID.class),
						EvidenceKind.valueOf(rs.getString("kind")), rs.getString("media_type"), rs.getLong("size_bytes"),
						EvidenceStatus.valueOf(rs.getString("status")), rs.getString("storage_key"),
						rs.getBytes("wrapped_key"), ReportStatus.valueOf(rs.getString("report_status"))))
				.optional()
				.orElseThrow(() -> ApiException.notFound("evidence.notFound"));
	}

	// --- viewing -------------------------------------------------------------------------

	/**
	 * Decrypts a file for a staff member. A verified profile only opens accepted files of published reports; the
	 * answer is the same 404 otherwise, so it cannot tell what exists. Logged before a byte is sent.
	 */
	public Content open(UUID evidenceId, UUID staffId, StaffRole role) throws IOException {
		requireEnabled();
		Row row = row(evidenceId, false);
		if (role == StaffRole.VERIFIED
				&& (row.status() != EvidenceStatus.ACCEPTED || row.reportStatus() != ReportStatus.PUBLISHED)) {
			throw ApiException.notFound("evidence.notFound");
		}
		jdbc.sql("INSERT INTO evidence_access (evidence_id, report_id, staff_id) VALUES (:e, :r, :s)")
				.param("e", evidenceId).param("r", row.reportId()).param("s", staffId).update();
		byte[] fileKey = cipher.unwrap(row.wrappedKey(), evidenceId);
		InputStream stored;
		try {
			stored = store.get(row.storageKey());
		}
		catch (FileNotFoundException e) {
			log.error("Evidence {} is in the database but not in the store", evidenceId);
			throw ApiException.notFound("evidence.notFound");
		}
		catch (IOException e) {
			log.error("Evidence store unreachable", e);
			throw ApiException.unavailable("evidence.store.unavailable", 60);
		}
		try {
			return new Content(evidenceId, row.mediaType(), row.size(),
					"preuve-" + evidenceId.toString().substring(0, 8) + extension(row.mediaType()),
					cipher.decrypt(stored, fileKey, evidenceId));
		}
		catch (IOException e) {
			stored.close();
			throw e;
		}
	}

	/** Published reports with at least one accepted file, latest first; {@code plate} narrows to one taxi. */
	@Transactional(readOnly = true)
	public VerifiedReportPage verifiedReports(String plate, int page, int size, Locale locale) {
		String normalized = plate == null || plate.isBlank() ? null
				: PlateNormalizer.normalizePlate(plate).orElse("#"); // unusable plate: no match, not every report
		String from = """
				FROM report r LEFT JOIN taxi t ON t.id = r.taxi_id
				WHERE r.status = 'PUBLISHED'
				  AND EXISTS (SELECT 1 FROM evidence e WHERE e.report_id = r.id AND e.status = 'ACCEPTED')
				  AND (CAST(:plate AS varchar) IS NULL OR t.plate_normalized = CAST(:plate AS varchar))
				""";
		List<UUID> ids = jdbc.sql("SELECT r.id " + from + " ORDER BY r.created_at DESC LIMIT :limit OFFSET :offset")
				.param("plate", normalized).param("limit", size).param("offset", (long) page * size)
				.query(UUID.class).list();
		long total = jdbc.sql("SELECT count(*) " + from).param("plate", normalized).query(Long.class).single();
		return new VerifiedReportPage(verified(ids, locale, false), page, size, total);
	}

	@Transactional(readOnly = true)
	public VerifiedReportDto verifiedReport(UUID reportId, Locale locale) {
		return verified(List.of(reportId), locale, true).stream().findFirst()
				.filter(r -> r.status() == ReportStatus.PUBLISHED && !r.evidence().isEmpty())
				.orElseThrow(() -> ApiException.notFound("report.notFound"));
	}

	private List<VerifiedReportDto> verified(List<UUID> ids, Locale locale, boolean withMetadata) {
		if (ids.isEmpty()) {
			return List.of();
		}
		String lang = SupportedLocales.contentLocale(locale);
		Map<UUID, Report> byId = reports.findAllById(ids).stream()
				.collect(Collectors.toMap(Report::getId, Function.identity()));
		Map<UUID, List<EvidenceDto>> evidence = evidenceOf(ids, true, withMetadata);
		return ids.stream().filter(byId::containsKey).map(byId::get).map(r -> new VerifiedReportDto(r.getId(),
				r.getIncidentTypeCode(), r.getVehicleKind(), r.getOccurredAt(), r.getCreatedAt(), r.getStatus(),
				r.getRawPlate(), r.getRawTaxiNumber(), r.getTaxi() == null ? null : TaxiRefDto.of(r.getTaxi()),
				AreaDto.of(r.getGovernorate(), lang), AreaDto.of(r.getPlacement().publicArea(), lang),
				r.getOtherDescription(), evidence.getOrDefault(r.getId(), List.of()))).toList();
	}

	private Map<UUID, List<EvidenceDto>> evidenceOf(List<UUID> reportIds, boolean acceptedOnly, boolean withMetadata) {
		Map<UUID, List<EvidenceDto>> result = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT id, report_id, kind, media_type, size_bytes, duration_ms, status, created_at, reviewed_at, sha256,
				       wrapped_key, metadata_enc
				FROM evidence WHERE report_id IN (:ids)""" + (acceptedOnly ? " AND status = 'ACCEPTED'" : "")
				+ " ORDER BY created_at")
				.param("ids", reportIds)
				.query((rs, n) -> result.computeIfAbsent(rs.getObject("report_id", UUID.class),
						k -> new ArrayList<>()).add(dto(rs, withMetadata)))
				.list();
		return result;
	}

	private EvidenceDto dto(ResultSet rs, boolean withMetadata) throws SQLException {
		UUID id = rs.getObject("id", UUID.class);
		Integer duration = rs.getObject("duration_ms", Integer.class);
		Timestamp reviewed = rs.getTimestamp("reviewed_at");
		EvidenceMetadata metadata = null;
		byte[] sealed = rs.getBytes("metadata_enc");
		if (withMetadata && sealed != null) {
			byte[] fileKey = cipher.unwrap(rs.getBytes("wrapped_key"), id);
			metadata = json.readValue(cipher.openSmall(sealed, fileKey, id), EvidenceMetadata.class);
		}
		return new EvidenceDto(id, EvidenceKind.valueOf(rs.getString("kind")), rs.getString("media_type"),
				rs.getLong("size_bytes"), duration, EvidenceStatus.valueOf(rs.getString("status")),
				rs.getTimestamp("created_at").toInstant(), reviewed == null ? null : reviewed.toInstant(),
				rs.getString("sha256"), metadata);
	}

	@Transactional(readOnly = true)
	public EvidenceAccessPage accessLog(int page, int size) {
		List<EvidenceAccessDto> items = jdbc.sql("""
				SELECT a.evidence_id, a.report_id, s.email, s.organisation, s.role, a.accessed_at
				FROM evidence_access a JOIN staff_account s ON s.id = a.staff_id
				ORDER BY a.accessed_at DESC, a.id DESC LIMIT :limit OFFSET :offset
				""")
				.param("limit", size).param("offset", (long) page * size)
				.query((rs, n) -> new EvidenceAccessDto(rs.getObject("evidence_id", UUID.class),
						rs.getObject("report_id", UUID.class), rs.getString("email"), rs.getString("organisation"),
						rs.getString("role"), rs.getTimestamp("accessed_at").toInstant()))
				.list();
		long total = jdbc.sql("SELECT count(*) FROM evidence_access").query(Long.class).single();
		return new EvidenceAccessPage(items, page, size, total);
	}

	// --- retention -----------------------------------------------------------------------

	/**
	 * Deletes the files nobody may see any more: detached (rejected, or their report deleted), of a withdrawn
	 * report, or older than the identifiers retention (the free text goes at the same age). A file the store
	 * could not delete stays listed and is retried next time.
	 */
	public int cleanup() {
		if (!availability.enabled()) {
			return 0; // the store can't be reached: keep the rows, so the files are deleted once it is configured
		}
		Instant before = Instant.now().minus(props.retention().reportIdentifiers());
		List<Object[]> doomed = jdbc.sql("""
				SELECT e.id, e.storage_key FROM evidence e LEFT JOIN report r ON r.id = e.report_id
				WHERE e.report_id IS NULL OR r.status = 'WITHDRAWN' OR r.created_at < :before
				""")
				.param("before", Timestamp.from(before))
				.query((rs, n) -> new Object[] { rs.getObject("id", UUID.class), rs.getString("storage_key") })
				.list();
		int deleted = 0;
		for (Object[] row : doomed) {
			if (deleteStored((UUID) row[0], (String) row[1])) {
				deleted++;
			}
		}
		jdbc.sql("DELETE FROM evidence_upload WHERE expires_at < now()").update();
		jdbc.sql("DELETE FROM evidence_access WHERE accessed_at < :before").param("before", Timestamp.from(before))
				.update();
		return deleted;
	}

	private boolean deleteStored(UUID evidenceId, String key) {
		try {
			store.delete(key);
		}
		catch (IOException | UncheckedIOException e) {
			log.warn("Evidence {} could not be deleted from the store; retried by the nightly cleanup", evidenceId, e);
			return false;
		}
		jdbc.sql("DELETE FROM evidence WHERE id = :id").param("id", evidenceId).update();
		return true;
	}

	private static String extension(String mediaType) {
		return switch (mediaType) {
			case "image/jpeg" -> ".jpg";
			case "image/png" -> ".png";
			case "image/webp" -> ".webp";
			case "image/heic" -> ".heic";
			case "video/mp4" -> ".mp4";
			case "video/quicktime" -> ".mov";
			case "application/pdf" -> ".pdf";
			default -> "";
		};
	}
}
