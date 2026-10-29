package tn.taxistes.taxonomy;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentTypeRepository extends JpaRepository<IncidentType, String> {

	List<IncidentType> findByActiveTrueOrderBySortOrder();

	boolean existsByCodeAndActiveTrue(String code);
}
