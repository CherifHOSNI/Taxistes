package tn.taxistes.moderation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.attestation.AttestationResult;
import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.evidence.EvidenceService;
import tn.taxistes.geo.AdminAreaLevel;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.geo.LatLon;
import tn.taxistes.geo.Placement;
import tn.taxistes.moderation.ModerationDtos.ActionDto;
import tn.taxistes.moderation.ModerationDtos.ActionType;
import tn.taxistes.moderation.ModerationDtos.FlagDto;
import tn.taxistes.moderation.ModerationDtos.ModerationReportDto;
import tn.taxistes.moderation.ModerationDtos.ModerationStats;
import tn.taxistes.moderation.ModerationDtos.Queue;
import tn.taxistes.moderation.ModerationDtos.QueueItem;
import tn.taxistes.moderation.ModerationDtos.QueuePage;
import tn.taxistes.privacy.PersonalData;
import tn.taxistes.report.ClientPlatform;
import tn.taxistes.report.Report;
import tn.taxistes.report.ReportRepository;
import tn.taxistes.report.ReportStatus;
import tn.taxistes.taxi.TaxiService;

/**
 * The moderation queue and the decisions taken on it. Every status change is logged in
 * {@code moderation_action} with the status before and after, closes the open flags of the report, and
 * keeps {@code taxi.report_count} in step (it counts PENDING and PUBLISHED reports).
 */
@Service
class ModerationService {

	private static final int EXCERPT_LENGTH = 140;
	private static final Set<ReportStatus> PUBLISHABLE = EnumSet.of(ReportStatus.PENDING, ReportStatus.HIDDEN);
	private static final Set<ReportStatus> HIDEABLE = EnumSet.of(ReportStatus.PENDING, ReportStatus.PUBLISHED);
	private static final Set<ReportStatus> REMOVABLE = EnumSet.of(ReportStatus.PENDING, ReportStatus.PUBLISHED,
			ReportStatus.HIDDEN);

	private final ReportRepository reports;
	private final TaxiService taxis;
	private final JdbcClient jdbc;
	private final EvidenceService evidence;

	ModerationService(ReportRepository reports, TaxiService taxis, JdbcClient jdbc, EvidenceService evidence) {
		this.reports = reports;
		this.taxis = taxis;
		this.jdbc = jdbc;
		this.evidence = evidence;
	}

	@Transactional(readOnly = true)
	public QueuePage queue(Queue queue, ClientPlatform platform, int page, int size, Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		String where = switch (queue) {
			case PENDING -> "r.status = 'PENDING'";
			case FLAGGED -> "EXISTS (SELECT 1 FROM report_flag f WHERE f.report_id = r.id AND f.status = 'OPEN')";
			case EVIDENCE -> "r.status <> 'WITHDRAWN' AND EXISTS (SELECT 1 FROM evidence e WHERE e.report_id = r.id "
					+ "AND e.status = 'PENDING')";
			case HIDDEN -> "r.status = 'HIDDEN'";
			case ALL -> "r.status <> 'WITHDRAWN'";
		} + (platform == null ? "" : " AND r.client_platform = :platform");
		String order = switch (queue) {
			// oldest first: whoever waited longest gets an answer first
			case PENDING, EVIDENCE -> "r.created_at ASC";
			case FLAGGED -> "open_flags DESC, r.created_at ASC";
			case HIDDEN, ALL -> "r.created_at DESC";
		};
		var items = jdbc.sql("""
				SELECT r.id, r.status, r.incident_type_code, r.occurred_at, r.created_at, r.client_platform,
				       r.attestation_result, left(r.other_description, %d) AS excerpt, r.raw_plate, r.raw_taxi_number,
				       g.code AS g_code, g.name_en, g.name_fr, g.name_ar,
				       (SELECT count(*) FROM report_flag f WHERE f.report_id = r.id AND f.status = 'OPEN') AS open_flags,
				       (SELECT count(*) FROM evidence e WHERE e.report_id = r.id AND e.status = 'PENDING') AS pending_evidence
				FROM report r LEFT JOIN admin_area g ON g.id = r.governorate_id
				WHERE %s
				ORDER BY %s
				LIMIT :limit OFFSET :offset
				""".formatted(EXCERPT_LENGTH, where, order));
		var count = jdbc.sql("SELECT count(*) FROM report r WHERE " + where);
		if (platform != null) {
			items = items.param("platform", platform.name());
			count = count.param("platform", platform.name());
		}
		List<QueueItem> rows = items.param("limit", size).param("offset", (long) page * size)
				.query((rs, n) -> queueItem(rs, lang))
				.list();
		return new QueuePage(rows, page, size, count.query(Long.class).single());
	}

	@Transactional(readOnly = true)
	public ModerationReportDto detail(UUID id, Locale locale) {
		Report r = reports.findById(id)
				.filter(x -> x.getStatus() != ReportStatus.WITHDRAWN)
				.orElseThrow(() -> ApiException.notFound("report.notFound"));
		return detail(r, SupportedLocales.contentLocale(locale));
	}

	@Transactional(readOnly = true)
	public ModerationStats stats() {
		return jdbc.sql("""
				SELECT
				  count(*) FILTER (WHERE status = 'PENDING') AS pending,
				  count(*) FILTER (WHERE status = 'HIDDEN') AS hidden,
				  count(*) FILTER (WHERE status = 'PUBLISHED' AND created_at > now() - interval '24 hours') AS recent,
				  (SELECT count(DISTINCT report_id) FROM report_flag WHERE status = 'OPEN') AS flagged,
				  (SELECT count(DISTINCT e.report_id) FROM evidence e JOIN report r ON r.id = e.report_id
				   WHERE e.status = 'PENDING' AND r.status <> 'WITHDRAWN') AS evidence
				FROM report
				""")
				.query((rs, n) -> new ModerationStats(rs.getLong("pending"), rs.getLong("flagged"),
						rs.getLong("hidden"), rs.getLong("recent"), rs.getLong("evidence")))
				.single();
	}

	@Transactional
	public ModerationReportDto act(UUID reportId, ActionType action, ReportStatus expected, String note,
			UUID staffId, Locale locale) {
		Report report = reports.findForUpdate(reportId)
				.filter(x -> x.getStatus() != ReportStatus.WITHDRAWN)
				.orElseThrow(() -> ApiException.notFound("report.notFound"));
		if (report.getStatus() != expected) {
			throw ApiException.conflict("moderation.conflict");
		}
		ReportStatus from = report.getStatus();
		ReportStatus to = switch (action) {
			case PUBLISH -> allowed(from, PUBLISHABLE, ReportStatus.PUBLISHED);
			case HIDE -> allowed(from, HIDEABLE, ReportStatus.HIDDEN);
			case REMOVE -> allowed(from, REMOVABLE, ReportStatus.REMOVED);
			case DISMISS_FLAGS -> {
				if (openFlags(reportId) == 0) {
					throw ApiException.badRequest("moderation.action.invalid");
				}
				yield from;
			}
			case AUTO_HIDE, EVIDENCE_ACCEPTED, EVIDENCE_REJECTED -> throw ApiException.badRequest("moderation.action.invalid");
		};
		FlagStatus flagOutcome = to == ReportStatus.HIDDEN || to == ReportStatus.REMOVED ? FlagStatus.UPHELD
				: FlagStatus.DISMISSED;
		transition(report, to);
		resolveFlags(reportId, flagOutcome);
		log(reportId, staffId, action, from, to, blankToNull(note));
		return detail(report, SupportedLocales.contentLocale(locale));
	}

	/**
	 * Called after a new flag: hides a published report once enough accounts flagged it, until a moderator
	 * looks. Not again once a moderator has kept it, or a handful of accounts could keep it off the map.
	 */
	@Transactional
	public void autoHideIfFlagged(UUID reportId, int threshold) {
		if (threshold <= 0 || openFlags(reportId) < threshold) {
			return;
		}
		Report report = reports.findForUpdate(reportId).orElseThrow();
		boolean keptByModerator = jdbc.sql("""
				SELECT count(*) FROM moderation_action
				WHERE report_id = :id AND staff_id IS NOT NULL AND action IN ('PUBLISH', 'DISMISS_FLAGS')
				""").param("id", reportId).query(Long.class).single() > 0;
		if (report.getStatus() != ReportStatus.PUBLISHED || keptByModerator) {
			return;
		}
		transition(report, ReportStatus.HIDDEN);
		log(reportId, null, ActionType.AUTO_HIDE, ReportStatus.PUBLISHED, ReportStatus.HIDDEN, null);
	}

	private static ReportStatus allowed(ReportStatus from, Set<ReportStatus> sources, ReportStatus to) {
		if (!sources.contains(from)) {
			throw ApiException.badRequest("moderation.action.invalid");
		}
		return to;
	}

	private void transition(Report report, ReportStatus to) {
		boolean counted = Report.isCounted(report.getStatus());
		report.moderate(to);
		if (report.getTaxi() != null && counted != Report.isCounted(to)) {
			if (counted) {
				taxis.uncountReport(report.getTaxi());
			}
			else {
				taxis.countReport(report.getTaxi());
			}
		}
		reports.flush();
	}

	private long openFlags(UUID reportId) {
		return jdbc.sql("SELECT count(*) FROM report_flag WHERE report_id = :id AND status = 'OPEN'")
				.param("id", reportId).query(Long.class).single();
	}

	private void resolveFlags(UUID reportId, FlagStatus outcome) {
		jdbc.sql("UPDATE report_flag SET status = :status, resolved_at = now() WHERE report_id = :id AND status = 'OPEN'")
				.param("status", outcome.name()).param("id", reportId).update();
	}

	private void log(UUID reportId, UUID staffId, ActionType action, ReportStatus from, ReportStatus to, String note) {
		jdbc.sql("""
				INSERT INTO moderation_action (id, report_id, staff_id, action, from_status, to_status, note)
				VALUES (:id, :report, :staff, :action, :from, :to, :note)
				""")
				.param("id", UUID.randomUUID())
				.param("report", reportId)
				.param("staff", staffId)
				.param("action", action.name())
				.param("from", from.name())
				.param("to", to.name())
				.param("note", note)
				.update();
	}

	private ModerationReportDto detail(Report r, String lang) {
		Placement p = r.getPlacement();
		LatLon point = r.getLocation() == null ? null : new LatLon(r.getLocation().getY(), r.getLocation().getX());
		List<FlagDto> flags = jdbc.sql("""
				SELECT id, reason, comment, status, created_at FROM report_flag WHERE report_id = :id ORDER BY created_at
				""")
				.param("id", r.getId())
				.query((rs, n) -> new FlagDto(rs.getObject("id", UUID.class), FlagReason.valueOf(rs.getString("reason")),
						rs.getString("comment"), FlagStatus.valueOf(rs.getString("status")), instant(rs, "created_at")))
				.list();
		List<ActionDto> history = jdbc.sql("""
				SELECT a.action, a.from_status, a.to_status, a.note, s.email, a.created_at
				FROM moderation_action a LEFT JOIN staff_account s ON s.id = a.staff_id
				WHERE a.report_id = :id ORDER BY a.created_at
				""")
				.param("id", r.getId())
				.query((rs, n) -> new ActionDto(ActionType.valueOf(rs.getString("action")),
						status(rs.getString("from_status")), status(rs.getString("to_status")), rs.getString("note"),
						rs.getString("email"), instant(rs, "created_at")))
				.list();
		return new ModerationReportDto(r.getId(), r.getStatus(), r.getIncidentTypeCode(), r.getOccurredAt(),
				r.getCreatedAt(), r.getClientPlatform(), r.getAttestationResult(), r.getLanguage(),
				r.getOtherDescription(), PersonalData.nameHints(r.getOtherDescription()), r.getRawPlate(),
				r.getRawTaxiNumber(), r.getLocationMode(), point,
				AreaDto.of(p.area(), lang), AreaDto.of(p.municipality(), lang), AreaDto.of(p.delegation(), lang),
				AreaDto.of(p.governorate(), lang), sameReporterReports(r), flags, history, evidence.forModeration(r.getId()));
	}

	/** How prolific the author is, without saying who: same account, or same install when anonymous. */
	private long sameReporterReports(Report r) {
		if (r.getReporterUserId() == null && r.getAnonInstallHash() == null) {
			return 0;
		}
		return jdbc.sql("""
				SELECT count(*) FROM report
				WHERE id <> :id AND ((:user::uuid IS NOT NULL AND reporter_user_id = :user::uuid)
				   OR (:install::varchar IS NOT NULL AND anon_install_hash = :install::varchar))
				""")
				.param("id", r.getId())
				.param("user", r.getReporterUserId())
				.param("install", r.getAnonInstallHash())
				.query(Long.class)
				.single();
	}

	private static QueueItem queueItem(ResultSet rs, String lang) throws SQLException {
		String code = rs.getString("g_code");
		AreaDto governorate = code == null ? null : new AreaDto(code, switch (lang) {
			case "fr" -> rs.getString("name_fr");
			case "ar-TN" -> rs.getString("name_ar");
			default -> rs.getString("name_en");
		}, AdminAreaLevel.GOVERNORATE);
		String platform = rs.getString("client_platform");
		String attestation = rs.getString("attestation_result");
		return new QueueItem(rs.getObject("id", UUID.class), ReportStatus.valueOf(rs.getString("status")),
				rs.getString("incident_type_code"), instant(rs, "occurred_at"), instant(rs, "created_at"),
				platform == null ? null : ClientPlatform.valueOf(platform),
				attestation == null ? null : AttestationResult.valueOf(attestation), rs.getLong("open_flags"),
				rs.getLong("pending_evidence"),
				rs.getString("excerpt"), rs.getString("raw_plate"), rs.getString("raw_taxi_number"), governorate);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp ts = rs.getTimestamp(column);
		return ts == null ? null : ts.toInstant();
	}

	private static ReportStatus status(String value) {
		return value == null ? null : ReportStatus.valueOf(value);
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}
}
