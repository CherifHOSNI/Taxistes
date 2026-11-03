package tn.taxistes.evidence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.report.ReportStatus;
import tn.taxistes.taxi.TaxiRefDto;
import tn.taxistes.taxonomy.VehicleKind;

/** Request/response shapes of the evidence APIs. */
public final class EvidenceDtos {

	private EvidenceDtos() {
	}

	public enum EvidenceStatus {
		/** Sent, not looked at yet: only moderators see it. */
		PENDING,
		/** A moderator found it relevant: verified profiles see it too. */
		ACCEPTED
	}

	@Schema(description = "Returned with a new report sent from an attested app: attach up to maxFiles files with "
			+ "POST /reports/{id}/evidence and this token in X-Evidence-Token, until expiresAt.")
	public record EvidenceUploadGrant(String token, Instant expiresAt, int maxFiles,
			@Schema(description = "Bytes allowed per photo (JPEG, PNG, WebP)") long maxPhotoBytes,
			@Schema(description = "Bytes allowed per PDF document") long maxDocumentBytes,
			@Schema(description = "Bytes allowed per video (MP4, MOV)") long maxVideoBytes,
			@Schema(description = "Seconds allowed per video") long maxVideoSeconds) {
	}

	@Schema(description = "A file attached to a report, as stored: metadata removed, encrypted.")
	public record EvidenceUploaded(UUID id, EvidenceKind kind, String mediaType, long sizeBytes, Integer durationMs,
			@Schema(description = "Files still allowed on this report") int remaining) {
	}

	@Schema(description = "One file, for staff and verified profiles; its bytes come from /admin/evidence/{id}/content")
	public record EvidenceDto(UUID id, EvidenceKind kind, String mediaType, long sizeBytes, Integer durationMs,
			EvidenceStatus status, Instant createdAt,
			@Schema(description = "When a moderator accepted it; NULL while PENDING") Instant reviewedAt) {
	}

	@Schema(description = "What a verified profile sees of a published report that has accepted evidence. No exact "
			+ "position and nothing about its author.")
	public record VerifiedReportDto(UUID id, String incidentType, VehicleKind vehicleKind, Instant occurredAt,
			Instant createdAt, ReportStatus status,
			@Schema(description = "As typed by the passenger") String rawPlate, String rawTaxiNumber,
			@Schema(description = "The taxi it was counted on, if any") TaxiRefDto taxi,
			AreaDto governorate, @Schema(description = "Municipality or délégation, never finer") AreaDto area,
			@Schema(description = "Free text, contact data already removed") String description,
			List<EvidenceDto> evidence) {
	}

	public record VerifiedReportPage(List<VerifiedReportDto> items, int page, int size, long totalItems) {
	}

	public record RejectEvidenceRequest(@Size(max = 500) @Schema(description = "Why, for the moderation log") String note) {
	}

	@Schema(description = "One opening of a file by a staff member or verified profile")
	public record EvidenceAccessDto(UUID evidenceId, UUID reportId, String staffEmail, String organisation,
			String role, Instant accessedAt) {
	}

	public record EvidenceAccessPage(List<EvidenceAccessDto> items, int page, int size, long totalItems) {
	}
}
