package tn.taxistes.report;

import java.sql.Timestamp;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.TaxistesProperties;

/**
 * Nightly retention of reports (see {@code taxistes.retention}):
 * <ul>
 * <li>WITHDRAWN and REMOVED reports are deleted, with their flags and moderation log;</li>
 * <li>older reports lose their install hash and free text: type, date, area and taxi stay, so the counts
 * don't change, but an old anonymous report no longer counts as a distinct device (plan §9.12);</li>
 * <li>taxis left without any report are deleted, so a plate is not kept once nothing refers to it.</li>
 * </ul>
 */
@Component
class ReportRetentionJob {

	private static final Logger log = LoggerFactory.getLogger(ReportRetentionJob.class);

	private final JdbcClient jdbc;
	private final TaxistesProperties.Retention retention;

	ReportRetentionJob(JdbcClient jdbc, TaxistesProperties properties) {
		this.jdbc = jdbc;
		this.retention = properties.retention();
	}

	@Scheduled(cron = "0 41 2 * * *", zone = "UTC")
	@Transactional
	public void purge() {
		Instant now = Instant.now();
		int closed = jdbc.sql("""
				DELETE FROM report
				WHERE status IN ('WITHDRAWN', 'REMOVED') AND status_changed_at < :before
				""")
				.param("before", Timestamp.from(now.minus(retention.closedReports())))
				.update();
		int scrubbed = jdbc.sql("""
				UPDATE report SET anon_install_hash = NULL, other_description = NULL
				WHERE created_at < :before AND (anon_install_hash IS NOT NULL OR other_description IS NOT NULL)
				""")
				.param("before", Timestamp.from(now.minus(retention.reportIdentifiers())))
				.update();
		int taxis = jdbc.sql("DELETE FROM taxi t WHERE NOT EXISTS (SELECT 1 FROM report r WHERE r.taxi_id = t.id)")
				.update();
		log.info("Retention: {} closed reports deleted, {} reports scrubbed, {} unreferenced taxis deleted", closed,
				scrubbed, taxis);
	}
}
