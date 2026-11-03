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
			@Schema(description = "Bytes allowed per photo (JPEG, PNG, WebP, HEIC)") long maxPhotoBytes,
			@Schema(description = "Bytes allowed per PDF document") long maxDocumentBytes,
			@Schema(description = "Bytes allowed per video (MP4, MOV)") long maxVideoBytes,
			@Schema(description = "Seconds allowed per video") long maxVideoSeconds) {
	}

	@Schema(description = "A file attached to a report, stored as sent (metadata included) and encrypted.")
	public record EvidenceUploaded(UUID id, EvidenceKind kind, String mediaType, long sizeBytes, Integer durationMs,
			@Schema(description = "SHA-256 of the bytes received, hex") String sha256,
			@Schema(description = "Files still allowed on this report") int remaining) {
	}

	@Schema(description = "One file, for staff and verified profiles; its bytes come from /admin/evidence/{id}/content")
	public record EvidenceDto(UUID id, EvidenceKind kind, String mediaType, long sizeBytes, Integer durationMs,
			EvidenceStatus status, Instant createdAt,
			@Schema(description = "When it was accepted (by a moderator, or on arrival when review is off); NULL while PENDING")
			Instant reviewedAt,
			@Schema(description = "SHA-256 of the file as received, hex: the downloaded file must match it") String sha256,
			@Schema(description = "What the file says about itself; only on single-report views") EvidenceMetadata metadata) {
	}

	@Schema(description = "Metadata read from the file as received (EXIF, QuickTime/MP4, PDF information). The summary "
			+ "fields are NULL when the file does not carry them: phones and pickers often drop the position.")
	public record EvidenceMetadata(
			@Schema(description = "When it was taken or created, as the file writes it", example = "2026:11:03 10:41:07 +01:00") String takenAt,
			Double latitude, Double longitude,
			@Schema(description = "Metres") Double altitude,
			@Schema(example = "Apple iPhone 15") String device,
			String software,
			@Schema(description = "PDF author") String author,
			@Schema(description = "Every tag read, for the record") List<MetadataTag> tags) {
	}

	public record MetadataTag(String directory, String name, String value) {
	}

	@Schema(description = "What a verified profile sees of a published report that has accepted evidence: nothing "
			+ "about its author, and not the report's own point (a file's metadata may still hold where it was taken).")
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
