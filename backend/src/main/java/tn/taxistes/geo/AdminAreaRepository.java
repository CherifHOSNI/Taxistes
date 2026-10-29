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

	long countByLevelAndGeomIsNull(AdminAreaLevel level);

	@Query(value = """
			SELECT a.* FROM admin_area a
			WHERE a.level = :level
			  AND a.geom IS NOT NULL
			  AND ST_Contains(a.geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326))
			LIMIT 1
			""", nativeQuery = true)
	Optional<AdminArea> findContaining(@Param("level") String level, @Param("lon") double lon, @Param("lat") double lat);

	default Optional<AdminArea> findGovernorateContaining(double lon, double lat) {
		return findContaining(AdminAreaLevel.GOVERNORATE.name(), lon, lat);
	}
}
