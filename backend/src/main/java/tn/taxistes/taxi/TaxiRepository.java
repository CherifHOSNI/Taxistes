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
}
