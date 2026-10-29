package tn.taxistes.geo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdminAreaRepository extends JpaRepository<AdminArea, UUID> {

	Optional<AdminArea> findByCode(String code);

	List<AdminArea> findByLevel(AdminAreaLevel level);

	List<AdminArea> findByLevelAndParentId(AdminAreaLevel level, UUID parentId);

	List<AdminArea> findByParentId(UUID parentId);

	List<AdminArea> findByLevelIn(List<AdminAreaLevel> levels);

	/**
	 * The smallest area of one level whose polygon contains the point. Areas of one level rarely
	 * overlap; when they do, the smaller one (planar area in degrees, then code) wins, on the server
	 * and in the apps alike.
	 */
	@Query(value = """
			SELECT a.* FROM admin_area a
			WHERE a.level = :level
			  AND a.geom IS NOT NULL
			  AND ST_Contains(a.geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326))
			ORDER BY ST_Area(a.geom), a.code
			LIMIT 1
			""", nativeQuery = true)
	Optional<AdminArea> findContaining(@Param("level") String level, @Param("lon") double lon, @Param("lat") double lat);

	/** Nearest point-only quartier of a municipality, within {@code maxMetres} (spherical distance). */
	@Query(value = """
			SELECT a.* FROM admin_area a
			WHERE a.level = 'NEIGHBOURHOOD'
			  AND a.geom IS NULL
			  AND a.municipality_id = :municipalityId
			  AND ST_DistanceSphere(a.centroid, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)) <= :maxMetres
			ORDER BY ST_DistanceSphere(a.centroid, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)), a.code
			LIMIT 1
			""", nativeQuery = true)
	Optional<AdminArea> findNearestPointNeighbourhood(@Param("municipalityId") UUID municipalityId,
			@Param("lon") double lon, @Param("lat") double lat, @Param("maxMetres") double maxMetres);

	/** Typeahead over the three languages (see {@code taxistes_search_key} in V5). */
	@Query(value = """
			SELECT a.* FROM admin_area a
			WHERE (a.search_key LIKE '%' || taxistes_search_key(:q) || '%' OR a.search_key % taxistes_search_key(:q))
			  AND (CAST(:level AS varchar) IS NULL OR a.level = CAST(:level AS varchar))
			  AND (CAST(:parentId AS uuid) IS NULL OR a.parent_id = CAST(:parentId AS uuid)
			       OR a.governorate_id = CAST(:parentId AS uuid))
			  AND a.level <> 'SECTOR'
			  AND a.valid_to IS NULL
			ORDER BY (a.search_key LIKE taxistes_search_key(:q) || '%') DESC,
			         similarity(a.search_key, taxistes_search_key(:q)) DESC, a.code
			LIMIT :limit
			""", nativeQuery = true)
	List<AdminArea> search(@Param("q") String q, @Param("level") String level, @Param("parentId") UUID parentId,
			@Param("limit") int limit);

	@Query(value = "SELECT version FROM gazetteer_meta", nativeQuery = true)
	String gazetteerVersion();
}
