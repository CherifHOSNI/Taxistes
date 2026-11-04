package tn.taxistes.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import tn.taxistes.evidence.EvidenceDtos.EvidenceUploadGrant;
import tn.taxistes.geo.AdminAreaLevel;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.geo.LatLon;
import tn.taxistes.privacy.PersonalData;
import tn.taxistes.taxi.TaxiRefDto;
import tn.taxistes.taxonomy.VehicleKind;

/** Request/response shapes of the reports API. */
public final class ReportDtos {

	private ReportDtos() {
	}

	@Schema(description = """
			Where it happened. EXACT and APPROXIMATE send `point` only; AREA sends `areaCode` only (a code \
			from /areas), so that no coordinates ever leave the device.""")
	public record ReportLocation(
			@NotNull @Schema(example = "APPROXIMATE") LocationMode mode,
			@Valid @Schema(description = "EXACT: the pin; APPROXIMATE: the pin snapped to 3 decimals") LatLon point,
			@Size(max = 16) @Schema(description = "AREA only", example = "TN-12-51") String areaCode) {
	}

	@Schema(description = "A new incident report. Everything except the incident type is optional.")
	public record CreateReportRequest(
			@Size(max = 32) @Schema(description = "Number painted on the taxi", example = "42") String taxiNumber,
			@Size(max = 32) @Schema(description = "Licence plate, any script/spacing", example = "123 تونس 4567") String plate,
			@NotBlank @Size(max = 40) @Schema(description = "Code from /incident-types", example = "REFUSED_TO_STOP") String incidentType,
			@Size(max = 1000) @Schema(description = "Free text; required when incidentType is OTHER") String description,
			@Schema(description = "When it happened; defaults to now") Instant occurredAt,
			@Valid @Schema(description = "Optional: no location means an unknown place") ReportLocation location,
			@Schema(description = "The kind of vehicle; TAXI when absent. The type must apply to it (see /incident-types)")
			VehicleKind vehicleKind) {
	}

	public record ReportCreatedResponse(UUID id, ReportStatus status,
			@Schema(description = "NULL when no location was given") LocationMode locationMode,
			@Schema(description = "The finest area the report was placed in") AreaDto area,
			AreaDto governorate, Instant createdAt,
			@Schema(description = "Contact data removed from the description before it was stored, so the app can "
					+ "tell its user; empty when nothing was removed") List<PersonalData.Kind> maskedData,
			@Schema(description = "Right to attach evidence files; only for reports sent from an attested Android or "
					+ "iOS app, NULL otherwise") EvidenceUploadGrant evidenceUpload) {
	}

	@Schema(description = "Anonymised public view of one report. Free text is withheld until moderation exists.")
	public record ReportCardDto(UUID id, String incidentType, Instant occurredAt, AreaDto governorate,
			@Schema(description = "The area of the report, coarsened to the municipality when it is a quartier") AreaDto area,
			@Schema(description = "~100 m grid cell; NULL for AREA reports") LatLon location,
			LocationMode locationMode, Instant createdAt,
			@Schema(description = "LOW for an isolated anonymous report; higher with a verified e-mail, a declared identity "
					+ "document or other people reporting the same taxi and problem") Reliability reliability,
			@Schema(description = "The public pseudonym of the author's account; NULL when sent without an account, or "
					+ "when the account was erased or suspended", example = "Jasmin_Tranquille_42") String author,
			VehicleKind vehicleKind,
			@Schema(description = "The taxi, only when its page is public (visibility threshold, plan §9.12); NULL "
					+ "otherwise or when the report names no taxi") TaxiRefDto taxi) {
	}

	@Schema(description = "Published reports of one taxi, latest first, as public cards")
	public record TaxiReportPage(List<ReportCardDto> items, int page, int size, long totalItems) {
	}

	@Schema(description = "One of the caller's own reports, as submitted (only ever shown to its author).")
	public record OwnReportDto(UUID id, String incidentType, ReportStatus status, Instant occurredAt,
			Instant createdAt, String taxiNumber, String plate, String description, AreaDto governorate,
			@Schema(description = "The picked area, or the finest area containing the point") AreaDto area,
			LatLon location, LocationMode locationMode,
			@Schema(description = "The author can still withdraw it: pending or published, and sent less than 30 days ago") boolean withdrawable,
			Reliability reliability, VehicleKind vehicleKind,
			@Schema(description = "Evidence files attached to it (seen by moderators and verified profiles only)") int evidenceCount) {
	}

	public record OwnReportPage(List<OwnReportDto> items, int page, int size, long totalItems) {
	}

	// --- GeoJSON ---------------------------------------------------------------------

	public record PointGeometry(String type, double[] coordinates) {
		static PointGeometry of(double lon, double lat) {
			return new PointGeometry("Point", new double[] { lon, lat });
		}
	}

	@Schema(description = "What the map needs to draw and open one report")
	public record ReportFeatureProperties(UUID id, String incidentType, Instant occurredAt,
			@Schema(description = "Governorate code, e.g. TN-11") String governorate, LocationMode locationMode) {
	}

	public record Feature(String type, PointGeometry geometry, ReportFeatureProperties properties) {
	}

	public record FeatureCollection(String type, List<Feature> features) {
		static FeatureCollection of(List<Feature> features) {
			return new FeatureCollection("FeatureCollection", features);
		}
	}

	public record HeatmapCell(double lon, double lat, long count) {
	}

	public record HeatmapResponse(double cellSizeDeg, List<HeatmapCell> cells) {
	}

	@Schema(description = "Published reports counted per area, AREA reports included")
	public record AreaStat(@Schema(example = "TN-12-51") String code, String name,
			@Schema(description = "A point inside the area, for a label or a bubble") LatLon centroid, long count) {
	}

	public record AreaStatsResponse(AdminAreaLevel level, List<AreaStat> areas) {
	}

	@Schema(description = "Problems reported in a zone by day of the week and time of day, in Tunis time. Never per taxi. "
			+ "A count below minCount is null: too few reports to mean anything.")
	public record TimeStats(
			@Schema(description = "The zone; null for the whole of Tunisia") AreaDto area,
			LocalDate from,
			LocalDate to,
			@Schema(description = "Published problem reports in the zone and period") long total,
			@Schema(example = "5") int minCount,
			@Schema(description = "First hour of each 3-hour slot, slot 0 to 7", example = "[0, 3, 6, 9, 12, 15, 18, 21]")
			List<Integer> slotStarts,
			@Schema(description = "One cell per weekday and slot (7 × 8)") List<TimeCell> cells,
			List<WeekdayCount> byWeekday,
			List<SlotCount> bySlot,
			@Schema(description = "The most reported problem types, at least minCount each, most frequent first")
			List<TypeCount> topTypes) {
	}

	public record TimeCell(@Schema(description = "ISO weekday, 1 = Monday") int weekday,
			@Schema(description = "0 to 7, see slotStarts") int slot,
			@Schema(description = "null below minCount") Long count) {
	}

	public record WeekdayCount(@Schema(description = "ISO weekday, 1 = Monday") int weekday,
			@Schema(description = "null below minCount") Long count) {
	}

	public record SlotCount(int slot, @Schema(description = "null below minCount") Long count) {
	}

	public record TypeCount(@Schema(example = "REFUSED_TO_STOP") String code, long count) {
	}
}
