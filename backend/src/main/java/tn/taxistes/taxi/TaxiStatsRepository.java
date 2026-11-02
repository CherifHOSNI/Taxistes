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

	/**
	 * {@code weightedPositiveShare}: share of positive reports where each report weighs 1, 2 or 3 by its
	 * reliability (view {@code report_reliability}).
	 */
	record Stats(long total, long positive, long low, long medium, long high, double weightedPositiveShare,
			Map<String, Long> byIncidentType, Instant firstReportedAt, Instant lastReportedAt) {
	}

	private final JdbcClient jdbc;
	private final TaxistesProperties.Taxis threshold;
	private final TaxistesProperties.Taxis.Badge badge;

	TaxiStatsRepository(JdbcClient jdbc, TaxistesProperties properties) {
		this.jdbc = jdbc;
		this.threshold = properties.taxis();
		this.badge = properties.taxis().badge();
	}

	/**
	 * Empty below the visibility threshold (plan §9.12), so a taxi with one or two reports cannot be told
	 * apart from one nobody reported. A device is an account or an app install; reports carrying neither
	 * count towards the total but not towards the devices.
	 */
	Optional<Stats> statsFor(UUID taxiId) {
		Optional<Stats> totals = jdbc.sql("""
				SELECT count(*) AS total, count(*) FILTER (WHERE t.polarity = 'POSITIVE') AS positive,
				       count(*) FILTER (WHERE rr.level = 'LOW') AS low,
				       count(*) FILTER (WHERE rr.level = 'MEDIUM') AS medium,
				       count(*) FILTER (WHERE rr.level = 'HIGH') AS high,
				       coalesce(sum(rr.weight) FILTER (WHERE t.polarity = 'POSITIVE'), 0)::float8 / sum(rr.weight) AS weighted_share,
				       min(r.occurred_at) AS first_at, max(r.occurred_at) AS last_at
				FROM report r
				JOIN incident_type t ON t.code = r.incident_type_code
				JOIN report_reliability rr ON rr.report_id = r.id AND rr.taxi_id = :id
				WHERE r.taxi_id = :id AND r.status = 'PUBLISHED'
				HAVING count(*) >= :minReports
				   AND count(DISTINCT COALESCE(r.reporter_user_id::text, r.anon_install_hash)) >= :minDevices
				""")
				.param("id", taxiId)
				.param("minReports", threshold.minReports())
				.param("minDevices", threshold.minDistinctDevices())
				.query((rs, i) -> new Stats(rs.getLong("total"), rs.getLong("positive"), rs.getLong("low"),
						rs.getLong("medium"), rs.getLong("high"), rs.getDouble("weighted_share"), new LinkedHashMap<>(),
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

	/**
	 * The "liked by passengers" badge, over the published reports of the badge window: enough praise from enough
	 * devices, a high reliability-weighted positive share, and no serious problem. A taxi with no report in the
	 * window gets no badge (the aggregates are null, so the condition is not true).
	 */
	boolean liked(UUID taxiId) {
		return jdbc.sql("""
				SELECT coalesce(
				       count(*) FILTER (WHERE t.polarity = 'POSITIVE') >= :minPraise
				   AND count(DISTINCT COALESCE(r.reporter_user_id::text, r.anon_install_hash))
				           FILTER (WHERE t.polarity = 'POSITIVE') >= :minDevices
				   AND coalesce(sum(rr.weight) FILTER (WHERE t.polarity = 'POSITIVE'), 0)::float8 / sum(rr.weight) >= :minShare
				   AND count(*) FILTER (WHERE t.polarity = 'NEGATIVE' AND t.severity >= :cancelSeverity) = 0,
				       false)
				FROM report r
				JOIN incident_type t ON t.code = r.incident_type_code
				JOIN report_reliability rr ON rr.report_id = r.id AND rr.taxi_id = :id
				WHERE r.taxi_id = :id AND r.status = 'PUBLISHED' AND r.occurred_at >= now() - :window * interval '1 second'
				""")
				.param("id", taxiId)
				.param("minPraise", badge.minPraise())
				.param("minDevices", badge.minDevices())
				.param("minShare", badge.minShare())
				.param("cancelSeverity", badge.cancelSeverity())
				.param("window", badge.window().toSeconds())
				.query(Boolean.class)
				.single();
	}

	/** Reports of one taxi weighted by reliability (1, 2 or 3 each): all of them, and the positive ones. */
	record Score(UUID taxiId, double total, double positive) {
	}

	/** Weighted report counts of every taxi above the visibility threshold, for the ranking. */
	List<Score> visibleScores() {
		return jdbc.sql("""
				SELECT r.taxi_id, sum(rr.weight) AS total,
				       coalesce(sum(rr.weight) FILTER (WHERE t.polarity = 'POSITIVE'), 0) AS positive
				FROM report r
				JOIN incident_type t ON t.code = r.incident_type_code
				JOIN report_reliability rr ON rr.report_id = r.id
				WHERE r.status = 'PUBLISHED' AND r.taxi_id IS NOT NULL
				GROUP BY r.taxi_id
				HAVING count(*) >= :minReports
				   AND count(DISTINCT COALESCE(r.reporter_user_id::text, r.anon_install_hash)) >= :minDevices
				""")
				.param("minReports", threshold.minReports())
				.param("minDevices", threshold.minDistinctDevices())
				.query((rs, i) -> new Score(rs.getObject("taxi_id", UUID.class), rs.getDouble("total"),
						rs.getDouble("positive")))
				.list();
	}

	private static Instant instant(OffsetDateTime value) {
		return value == null ? null : value.toInstant();
	}
}
