package tn.taxistes.moderation;

import java.util.UUID;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.moderation.ModerationDtos.FlagRequest;
import tn.taxistes.privacy.TextMasker;
import tn.taxistes.report.ReportStatus;

/** Signed-in users flag published reports; enough flags hide a report until a moderator decides. */
@Service
class FlagService {

	static final int COMMENT_LENGTH = 500;

	private final JdbcClient jdbc;
	private final ModerationService moderation;
	private final int autoHideFlags;
	private final TextMasker masker;

	FlagService(JdbcClient jdbc, ModerationService moderation, TaxistesProperties props, TextMasker masker) {
		this.jdbc = jdbc;
		this.masker = masker;
		this.moderation = moderation;
		this.autoHideFlags = props.moderation().autoHideFlags();
	}

	/** Idempotent: flagging the same report twice keeps the first flag. */
	@Transactional
	public void flag(UUID reportId, UUID userId, FlagRequest req) {
		boolean published = jdbc.sql("SELECT count(*) FROM report WHERE id = :id AND status = :status")
				.param("id", reportId)
				.param("status", ReportStatus.PUBLISHED.name())
				.query(Long.class)
				.single() > 0;
		if (!published) {
			throw ApiException.notFound("report.notFound");
		}
		int inserted = jdbc.sql("""
				INSERT INTO report_flag (id, report_id, flagger_user_id, reason, comment)
				VALUES (:id, :report, :user, :reason, :comment)
				ON CONFLICT (report_id, flagger_user_id) DO NOTHING
				""")
				.param("id", UUID.randomUUID())
				.param("report", reportId)
				.param("user", userId)
				.param("reason", req.reason().name())
				.param("comment", req.comment() == null || req.comment().isBlank() ? null
						: masker.mask(req.comment().strip(), LocaleContextHolder.getLocale(), COMMENT_LENGTH).text())
				.update();
		if (inserted > 0) {
			moderation.autoHideIfFlagged(reportId, autoHideFlags);
		}
	}
}
