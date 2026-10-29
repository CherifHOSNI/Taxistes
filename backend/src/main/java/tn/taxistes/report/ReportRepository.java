package tn.taxistes.report;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, UUID> {

	Page<Report> findByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId, Pageable pageable);

	Optional<Report> findByIdAndReporterUserId(UUID id, UUID reporterUserId);

	List<Report> findByReporterUserIdAndStatusIn(UUID reporterUserId, List<ReportStatus> statuses);
}
