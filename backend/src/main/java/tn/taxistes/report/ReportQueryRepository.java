package tn.taxistes.report;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tn.taxistes.geo.AdminAreaLevel;
import tn.taxistes.geo.BoundingBox;
import tn.taxistes.geo.GeoUtils;

/**
 * Read side for the public map. Only {@code PUBLISHED} reports are visible and every
 * coordinate is snapped to the coarse grid on the way out, whatever precision was stored.
 */
@Repository
class ReportQueryRepository {

	record MapPoint(UUID id, String incidentType, Instant occurredAt, LocationMode mode,
			String governorateCode, double lon, double lat) {
	}

	record AreaCount(String code, String nameEn, String nameFr, String nameAr, Double lon, Double lat, long count) {
	}

	record HeatCell(double lon, double lat, long count) {
	}

	private final JdbcClient jdbc;

	ReportQueryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Reliability of each report, from the {@code report_reliability} view (computed when read). */
	Map<UUID, Reliability> reliabilityOf(Collection<UUID> reportIds) {
		if (reportIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Reliability> levels = new HashMap<>();
		jdbc.sql("SELECT report_id, level FROM report_reliability WHERE report_id IN (:ids)")
				.param("ids", reportIds)
				.query((rs, i) -> Map.entry(rs.getObject("report_id", UUID.class), Reliability.valueOf(rs.getString("level"))))
				.list()
				.forEach(e -> levels.put(e.getKey(), e.getValue()));
		return levels;
	}

	List<MapPoint> findPublishedInBox(BoundingBox box, Instant since, List<String> types, int limit) {
		StringBuilder sql = new StringBuilder("""
				SELECT r.id, r.incident_type_code, r.occurred_at, r.location_mode,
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
						LocationMode.valueOf(rs.getString("location_mode")),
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

	/**
	 * Published reports per area of one level, located by their denormalised area column, so AREA reports
	 * (no coordinates) count too. {@code box} keeps the areas whose polygon or centroid touches it.
	 */
	List<AreaCount> countByArea(AdminAreaLevel level, BoundingBox box, Instant since, List<String> types) {
		String column = switch (level) {
			case GOVERNORATE -> "governorate_id";
			case DELEGATION -> "delegation_id";
			case MUNICIPALITY -> "municipality_id";
			default -> "area_id";
		};
		StringBuilder sql = new StringBuilder("""
				SELECT a.code, a.name_en, a.name_fr, a.name_ar, ST_X(a.centroid) AS lon, ST_Y(a.centroid) AS lat,
				       count(*) AS cnt
				FROM report r
				JOIN admin_area a ON a.id = r.%s
				WHERE r.status = 'PUBLISHED'
				  AND a.level = :level
				""".formatted(column));
		if (box != null) {
			sql.append(" AND coalesce(a.geom, a.centroid) && ST_MakeEnvelope(:west, :south, :east, :north, 4326)");
		}
		appendFilters(sql, since, types);
		sql.append(" GROUP BY a.id ORDER BY cnt DESC, a.code");
		JdbcClient.StatementSpec spec = jdbc.sql(sql.toString()).param("level", level.name());
		return (box == null ? bindFilters(spec, since, types) : bind(spec, box, since, types))
				.query((rs, i) -> new AreaCount(rs.getString("code"), rs.getString("name_en"), rs.getString("name_fr"),
						rs.getString("name_ar"), rs.getObject("lon", Double.class), rs.getObject("lat", Double.class),
						rs.getLong("cnt")))
				.list();
	}

	record SlotCount(int weekday, int slot, long count) {
	}

	record TypeCount(String code, long count) {
	}

	/** {@code column}: the report's area column of the zone's level; null with {@code areaId} for all of Tunisia. */
	private static final String TIME_FILTER = """
			FROM report r
			WHERE r.status = 'PUBLISHED'
			  AND r.occurred_at >= :since
			  AND r.incident_type_code IN (SELECT code FROM incident_type WHERE polarity = 'NEGATIVE')
			""";

	/** Published problems per ISO weekday and 3-hour slot of their local (Tunis) time. */
	List<SlotCount> countByWeekdayAndSlot(String column, UUID areaId, Instant since) {
		StringBuilder sql = new StringBuilder("""
				SELECT extract(isodow FROM r.occurred_at AT TIME ZONE 'Africa/Tunis')::int AS weekday,
				       extract(hour FROM r.occurred_at AT TIME ZONE 'Africa/Tunis')::int / 3 AS slot,
				       count(*) AS cnt
				""").append(TIME_FILTER);
		appendArea(sql, column);
		sql.append(" GROUP BY 1, 2");
		return bindArea(jdbc.sql(sql.toString()), areaId, since)
				.query((rs, i) -> new SlotCount(rs.getInt("weekday"), rs.getInt("slot"), rs.getLong("cnt")))
				.list();
	}

	/** The most reported problem types of the zone, at least {@code min} each. */
	List<TypeCount> topTypes(String column, UUID areaId, Instant since, int min, int limit) {
		StringBuilder sql = new StringBuilder("SELECT r.incident_type_code AS code, count(*) AS cnt ").append(TIME_FILTER);
		appendArea(sql, column);
		sql.append(" GROUP BY r.incident_type_code HAVING count(*) >= :min ORDER BY cnt DESC, code LIMIT :limit");
		return bindArea(jdbc.sql(sql.toString()), areaId, since).param("min", min).param("limit", limit)
				.query((rs, i) -> new TypeCount(rs.getString("code"), rs.getLong("cnt")))
				.list();
	}

	private static void appendArea(StringBuilder sql, String column) {
		if (column != null) {
			sql.append(" AND r.").append(column).append(" = :area");
		}
	}

	private static JdbcClient.StatementSpec bindArea(JdbcClient.StatementSpec spec, UUID areaId, Instant since) {
		spec = spec.param("since", OffsetDateTime.ofInstant(since, ZoneOffset.UTC));
		return areaId == null ? spec : spec.param("area", areaId);
	}

	private static void appendFilters(StringBuilder sql, Instant since, List<String> types) {
		if (since != null) {
			sql.append(" AND r.occurred_at >= :since");
		}
		if (types != null && !types.isEmpty()) {
			sql.append(" AND r.incident_type_code IN (:types)");
		}
		else {
			// the map shows problems; praise for good taxis only appears when asked for by type
			sql.append(" AND r.incident_type_code IN (SELECT code FROM incident_type WHERE polarity = 'NEGATIVE')");
		}
	}

	private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, BoundingBox box, Instant since,
			List<String> types) {
		spec = spec.param("west", box.west()).param("south", box.south())
				.param("east", box.east()).param("north", box.north());
		return bindFilters(spec, since, types);
	}

	private static JdbcClient.StatementSpec bindFilters(JdbcClient.StatementSpec spec, Instant since,
			List<String> types) {
		if (since != null) {
			spec = spec.param("since", OffsetDateTime.ofInstant(since, ZoneOffset.UTC));
		}
		if (types != null && !types.isEmpty()) {
			spec = spec.param("types", types);
		}
		return spec;
	}
}
