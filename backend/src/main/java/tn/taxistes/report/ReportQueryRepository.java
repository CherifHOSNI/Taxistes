package tn.taxistes.report;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tn.taxistes.geo.BoundingBox;
import tn.taxistes.geo.GeoUtils;

/**
 * Read side for the public map. Only {@code PUBLISHED} reports are visible and every
 * coordinate is snapped to the coarse grid on the way out, whatever precision was stored.
 */
@Repository
class ReportQueryRepository {

	record MapPoint(UUID id, String incidentType, Instant occurredAt, LocationPrecision precision,
			String governorateCode, double lon, double lat) {
	}

	record HeatCell(double lon, double lat, long count) {
	}

	private final JdbcClient jdbc;

	ReportQueryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<MapPoint> findPublishedInBox(BoundingBox box, Instant since, List<String> types, int limit) {
		StringBuilder sql = new StringBuilder("""
				SELECT r.id, r.incident_type_code, r.occurred_at, r.location_precision,
				       ST_X(r.location) AS lon, ST_Y(r.location) AS lat, g.code AS governorate_code
				FROM report r
				LEFT JOIN admin_area g ON g.id = r.governorate_id
				WHERE r.status = 'PUBLISHED'
				  AND r.location IS NOT NULL
				  AND r.location && ST_MakeEnvelope(:west, :south, :east, :north, 4326)
				""");
		appendFilters(sql, since, types);
		sql.append(" ORDER BY r.occurred_at DESC LIMIT :limit");
		return bind(jdbc.sql(sql.toString()), box, since, types)
				.param("limit", limit)
				.query((rs, i) -> new MapPoint(
						rs.getObject("id", UUID.class),
						rs.getString("incident_type_code"),
						rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
						LocationPrecision.valueOf(rs.getString("location_precision")),
						rs.getString("governorate_code"),
						GeoUtils.snap(rs.getDouble("lon")),
						GeoUtils.snap(rs.getDouble("lat"))))
				.list();
	}

	List<HeatCell> heatmap(BoundingBox box, double cellDeg, Instant since, List<String> types) {
		StringBuilder sql = new StringBuilder("""
				SELECT floor(ST_X(r.location) / :cell) AS gx, floor(ST_Y(r.location) / :cell) AS gy, count(*) AS cnt
				FROM report r
				WHERE r.status = 'PUBLISHED'
				  AND r.location IS NOT NULL
				  AND r.location && ST_MakeEnvelope(:west, :south, :east, :north, 4326)
				""");
		appendFilters(sql, since, types);
		sql.append(" GROUP BY gx, gy");
		return bind(jdbc.sql(sql.toString()), box, since, types)
				.param("cell", cellDeg)
				.query((rs, i) -> new HeatCell(
						(rs.getDouble("gx") + 0.5) * cellDeg,
						(rs.getDouble("gy") + 0.5) * cellDeg,
						rs.getLong("cnt")))
				.list();
	}

	private static void appendFilters(StringBuilder sql, Instant since, List<String> types) {
		if (since != null) {
			sql.append(" AND r.occurred_at >= :since");
		}
		if (types != null && !types.isEmpty()) {
			sql.append(" AND r.incident_type_code IN (:types)");
		}
	}

	private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, BoundingBox box, Instant since,
			List<String> types) {
		spec = spec.param("west", box.west()).param("south", box.south())
				.param("east", box.east()).param("north", box.north());
		if (since != null) {
			spec = spec.param("since", OffsetDateTime.ofInstant(since, ZoneOffset.UTC));
		}
		if (types != null && !types.isEmpty()) {
			spec = spec.param("types", types);
		}
		return spec;
	}
}
