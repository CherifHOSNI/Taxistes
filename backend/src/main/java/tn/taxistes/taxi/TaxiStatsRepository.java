package tn.taxistes.taxi;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Published-report aggregates per taxi (plain SQL — no entity graph needed). */
@Repository
class TaxiStatsRepository {

	record Stats(long total, Map<String, Long> byIncidentType, Instant firstReportedAt, Instant lastReportedAt) {
	}

	private final JdbcClient jdbc;

	TaxiStatsRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	Stats statsFor(UUID taxiId) {
		Map<String, Long> byType = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT incident_type_code AS code, count(*) AS cnt
				FROM report
				WHERE taxi_id = :id AND status = 'PUBLISHED'
				GROUP BY incident_type_code
				ORDER BY cnt DESC
				""")
				.param("id", taxiId)
				.query((rs, i) -> Map.entry(rs.getString("code"), rs.getLong("cnt")))
				.list()
				.forEach(e -> byType.put(e.getKey(), e.getValue()));

		long total = byType.values().stream().mapToLong(Long::longValue).sum();

		return jdbc.sql("""
				SELECT min(occurred_at) AS first_at, max(occurred_at) AS last_at
				FROM report
				WHERE taxi_id = :id AND status = 'PUBLISHED'
				""")
				.param("id", taxiId)
				.query((rs, i) -> new Stats(total, byType, instant(rs.getObject("first_at", OffsetDateTime.class)),
						instant(rs.getObject("last_at", OffsetDateTime.class))))
				.single();
	}

	private static Instant instant(OffsetDateTime value) {
		return value == null ? null : value.toInstant();
	}
}
