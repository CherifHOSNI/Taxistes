package tn.taxistes.report;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;
import tn.taxistes.taxonomy.Polarity;

public interface ReportRepository extends JpaRepository<Report, UUID> {

	Page<Report> findByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId, Pageable pageable);

	Optional<Report> findByIdAndReporterUserId(UUID id, UUID reporterUserId);

	List<Report> findByReporterUserIdAndStatusIn(UUID reporterUserId, List<ReportStatus> statuses);

	/** Published reports of one taxi whose type has one of these polarities, latest first. */
	@Query(value = """
			select r from Report r
			where r.taxi.id = :taxiId and r.status = tn.taxistes.report.ReportStatus.PUBLISHED
			  and r.incidentTypeCode in (select t.code from IncidentType t where t.polarity in :polarities)
			order by r.occurredAt desc, r.id
			""")
	Page<Report> findPublishedForTaxi(UUID taxiId, Collection<Polarity> polarities, Pageable pageable);

	/** Serialises moderator decisions (and auto-hiding) on one report. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Report r where r.id = :id")
	Optional<Report> findForUpdate(UUID id);
}
