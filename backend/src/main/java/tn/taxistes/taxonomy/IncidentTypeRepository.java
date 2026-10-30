package tn.taxistes.taxonomy;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentTypeRepository extends JpaRepository<IncidentType, String> {

	List<IncidentType> findByActiveTrueOrderBySortOrder();

	Optional<IncidentType> findByCodeAndActiveTrue(String code);
}
