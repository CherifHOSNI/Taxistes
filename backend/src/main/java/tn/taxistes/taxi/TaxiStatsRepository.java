package tn.taxistes.taxi;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tn.taxistes.common.TaxistesProperties;

/** Published-report aggregates per taxi (plain SQL — no entity graph needed). */
@Repository
class TaxiStatsRepository {

	record Stats(long total, long positive, Map<String, Long> byIncidentType, Instant firstReportedAt,
			Instant lastReportedAt) {
	}

	private final JdbcClient jdbc;
	private final TaxistesProperties.Taxis threshold;

	TaxiStatsRepository(JdbcClient jdbc, TaxistesProperties properties) {
		this.jdbc = jdbc;
		this.threshold = properties.taxis();
	}

	/**
	 * Empty below the visibility threshold (plan §9.12), so a taxi with one or two reports cannot be told
	 * apart from one nobody reported. A device is an account or an app install; reports carrying neither
	 * count towards the total but not towards the devices.
	 */
	Optional<Stats> statsFor(UUID taxiId) {
		Optional<Stats> totals = jdbc.sql("""
				SELECT count(*) AS total, count(*) FILTER (WHERE t.polarity = 'POSITIVE') AS positive,
				       min(r.occurred_at) AS first_at, max(r.occurred_at) AS last_at
				FROM report r
				JOIN incident_type t ON t.code = r.incident_type_code
				WHERE r.taxi_id = :id AND r.status = 'PUBLISHED'
				HAVING count(*) >= :minReports
				   AND count(DISTINCT COALESCE(r.reporter_user_id::text, r.anon_install_hash)) >= :minDevices
				""")
				.param("id", taxiId)
				.param("minReports", threshold.minReports())
				.param("minDevices", threshold.minDistinctDevices())
				.query((rs, i) -> new Stats(rs.getLong("total"), rs.getLong("positive"), new LinkedHashMap<>(),
						instant(rs.getObject("first_at", OffsetDateTime.class)),
						instant(rs.getObject("last_at", OffsetDateTime.class))))
				.optional();
		totals.ifPresent(stats -> jdbc.sql("""
				SELECT incident_type_code AS code, count(*) AS cnt
				FROM report
				WHERE taxi_id = :id AND status = 'PUBLISHED'
				GROUP BY incident_type_code
				ORDER BY cnt DESC
				""")
				.param("id", taxiId)
				.query((rs, i) -> Map.entry(rs.getString("code"), rs.getLong("cnt")))
				.list()
				.forEach(e -> stats.byIncidentType().put(e.getKey(), e.getValue())));
		return totals;
	}

	record Score(UUID taxiId, long total, long positive) {
	}

	/** Report counts of every taxi above the visibility threshold, for the ranking. */
	List<Score> visibleScores() {
		return jdbc.sql("""
				SELECT r.taxi_id, count(*) AS total, count(*) FILTER (WHERE t.polarity = 'POSITIVE') AS positive
				FROM report r
				JOIN incident_type t ON t.code = r.incident_type_code
				WHERE r.status = 'PUBLISHED' AND r.taxi_id IS NOT NULL
				GROUP BY r.taxi_id
				HAVING count(*) >= :minReports
				   AND count(DISTINCT COALESCE(r.reporter_user_id::text, r.anon_install_hash)) >= :minDevices
				""")
				.param("minReports", threshold.minReports())
				.param("minDevices", threshold.minDistinctDevices())
				.query((rs, i) -> new Score(rs.getObject("taxi_id", UUID.class), rs.getLong("total"),
						rs.getLong("positive")))
				.list();
	}

	private static Instant instant(OffsetDateTime value) {
		return value == null ? null : value.toInstant();
	}
}
