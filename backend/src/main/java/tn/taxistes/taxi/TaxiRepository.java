package tn.taxistes.taxi;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaxiRepository extends JpaRepository<Taxi, UUID> {

	Optional<Taxi> findByPlateNormalized(String plateNormalized);

	Optional<Taxi> findByPlateNormalizedIsNullAndTaxiNumberAndGovernorate_Id(String taxiNumber, UUID governorateId);

	List<Taxi> findByTaxiNumberOrderByReportCountDesc(String taxiNumber);

	@Modifying
	@Query("update Taxi t set t.reportCount = t.reportCount + 1 where t.id = :id")
	void incrementReportCount(@Param("id") UUID id);

	@Modifying
	@Query("update Taxi t set t.reportCount = t.reportCount - 1 where t.id = :id and t.reportCount > 0")
	void decrementReportCount(@Param("id") UUID id);

	/**
	 * A vehicle is the kind most of its pending and published reports say, the latest breaking a tie: one wrong
	 * report can't turn a taxi into a louage. Unchanged when it has none left.
	 */
	@Modifying(flushAutomatically = true)
	@Query(value = """
			UPDATE taxi SET vehicle_kind = COALESCE((
			    SELECT r.vehicle_kind FROM report r
			    WHERE r.taxi_id = :id AND r.status IN ('PENDING', 'PUBLISHED')
			    GROUP BY r.vehicle_kind
			    ORDER BY count(*) DESC, max(r.created_at) DESC
			    LIMIT 1), vehicle_kind)
			WHERE id = :id""", nativeQuery = true)
	void recomputeVehicleKind(@Param("id") UUID id);
}
