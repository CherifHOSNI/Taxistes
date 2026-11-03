package tn.taxistes.moderation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tn.taxistes.attestation.AttestationResult;
import tn.taxistes.evidence.EvidenceDtos.EvidenceDto;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.geo.LatLon;
import tn.taxistes.privacy.PersonalData;
import tn.taxistes.report.ClientPlatform;
import tn.taxistes.report.LocationMode;
import tn.taxistes.report.ReportStatus;

/** Request/response shapes of the staff, moderation and flag APIs. */
public final class ModerationDtos {

	private ModerationDtos() {
	}

	// --- staff accounts ------------------------------------------------------------------

	public record StaffLoginRequest(
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 128) String password,
			@NotBlank @Size(max = 10) @Schema(description = "6-digit code from the authenticator app") String code) {
	}

	@Schema(description = "Staff bearer token. There is no refresh token: sign in again when it expires.")
	public record StaffSession(String accessToken, Instant expiresAt, StaffDto staff) {
	}

	public record StaffDto(UUID id, String email, StaffRole role,
			@Schema(description = "Who a VERIFIED profile works for") String organisation, Instant createdAt,
			Instant lastLoginAt, boolean disabled, @Schema(description = "Password and authenticator are set") boolean setUp) {

		static StaffDto of(StaffAccount s) {
			return new StaffDto(s.getId(), s.getEmail(), s.getRole(), s.getOrganisation(), s.getCreatedAt(),
					s.getLastLoginAt(), s.isDisabled(), s.isSetUp());
		}
	}

	public record SetupTokenRequest(@NotBlank @Size(max = 64) String token) {
	}

	@Schema(description = "Secret to add to an authenticator app (manually or through the otpauth URI).")
	public record TotpEnrolment(String email, String secret, String otpauthUri) {
	}

	public record CompleteSetupRequest(
			@NotBlank @Size(max = 64) String token,
			@NotBlank @Size(min = 12, max = 128) String password,
			@NotBlank @Size(max = 10) String code) {
	}

	public record CreateStaffRequest(@NotBlank @Email @Size(max = 254) String email, @NotNull StaffRole role,
			@Size(max = 120) @Schema(description = "Required for VERIFIED: the organisation the person works for",
					example = "Ministère du Transport") String organisation) {
	}

	@Schema(description = "Hand the token to the person over a trusted channel: it opens /admin/setup once, "
			+ "until expiresAt.")
	public record StaffSetupLink(StaffDto staff, String setupToken, Instant expiresAt) {
	}

	// --- moderation ----------------------------------------------------------------------

	public enum Queue {
		/** Waiting for a first decision (web reports, or every report when auto-publish is off). */
		PENDING,
		/** With open flags, most flagged first. */
		FLAGGED,
		/** With evidence waiting for review, oldest first. */
		EVIDENCE,
		HIDDEN,
		ALL
	}

	public enum ActionType {
		PUBLISH, HIDE, REMOVE,
		/** Keep the report as it is and close its open flags. */
		DISMISS_FLAGS,
		/** Recorded by the server when enough flags hide a report; cannot be requested. */
		AUTO_HIDE,
		/** Recorded by the evidence endpoints (accept, reject); cannot be requested here. */
		EVIDENCE_ACCEPTED, EVIDENCE_REJECTED
	}

	public record QueueItem(UUID id, ReportStatus status, String incidentType, Instant occurredAt, Instant createdAt,
			ClientPlatform platform, AttestationResult attestation, long openFlags,
			@Schema(description = "Attached files waiting for review") long pendingEvidence,
			@Schema(description = "First characters of the free text, if any") String excerpt,
			String rawPlate, String rawTaxiNumber, AreaDto governorate) {
	}

	public record QueuePage(List<QueueItem> items, int page, int size, long totalElements) {
	}

	public record FlagDto(UUID id, FlagReason reason, String comment, FlagStatus status, Instant createdAt) {
	}

	public record ActionDto(ActionType action, ReportStatus fromStatus, ReportStatus toStatus, String note,
			@Schema(description = "null for automatic actions") String staffEmail, Instant createdAt) {
	}

	@Schema(description = "Everything moderators may see. Never shown to the public: free text, raw plate, "
			+ "exact point.")
	public record ModerationReportDto(UUID id, ReportStatus status, String incidentType, Instant occurredAt,
			Instant createdAt, ClientPlatform platform, AttestationResult attestation, String language,
			@Schema(description = "Contact data in it was already replaced when the report was sent") String description,
			@Schema(description = "Words of the description that look like a first name, for the moderator to check: "
					+ "a report must not name the driver") List<PersonalData.Span> nameHints,
			String rawPlate, String rawTaxiNumber, LocationMode locationMode,
			@Schema(description = "As stored: exact for EXACT, snapped for APPROXIMATE") LatLon point,
			AreaDto area, AreaDto municipality, AreaDto delegation, AreaDto governorate,
			@Schema(description = "Other reports from the same account or install, any status") long sameReporterReports,
			List<FlagDto> flags, List<ActionDto> history,
			@Schema(description = "Attached files, any status") List<EvidenceDto> evidence) {
	}

	public record ModerationActionRequest(
			@NotNull ActionType action,
			@NotNull @Schema(description = "Status the moderator saw; 409 if it changed meanwhile") ReportStatus expectedStatus,
			@Size(max = 500) String note) {
	}

	public record ModerationStats(long pending, long flagged, long hidden, long publishedLast24h,
			@Schema(description = "Reports with evidence waiting for review") long evidence) {
	}

	// --- flags ---------------------------------------------------------------------------

	public record FlagRequest(@NotNull FlagReason reason,
			@Size(max = 500) @Schema(description = "Seen by moderators only") String comment) {
	}
}
