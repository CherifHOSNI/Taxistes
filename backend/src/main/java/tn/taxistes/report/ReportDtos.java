package tn.taxistes.report;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tn.taxistes.geo.AreaDto;

/** Request/response shapes of the reports API. */
public final class ReportDtos {

	private ReportDtos() {
	}

	@Schema(description = "WGS84 coordinates")
	public record LatLon(
			@NotNull @DecimalMin("-90") @DecimalMax("90") @Schema(example = "36.8065") Double lat,
			@NotNull @DecimalMin("-180") @DecimalMax("180") @Schema(example = "10.1815") Double lon) {
	}

	@Schema(description = "A new incident report. Everything except the incident type is optional.")
	public record CreateReportRequest(
			@Size(max = 32) @Schema(description = "Number painted on the taxi", example = "42") String taxiNumber,
			@Size(max = 32) @Schema(description = "Licence plate, any script/spacing", example = "123 تونس 4567") String plate,
			@NotBlank @Size(max = 40) @Schema(description = "Code from /incident-types", example = "REFUSED_TO_STOP") String incidentType,
			@Size(max = 1000) @Schema(description = "Free text; required when incidentType is OTHER") String description,
			@Schema(description = "When it happened; defaults to now") Instant occurredAt,
			@Valid @Schema(description = "Where it happened (GPS fix or dragged pin)") LatLon location,
			@Schema(description = "false (default): only a ~100 m grid cell is stored. true: exact pin kept for moderators.") Boolean shareExactLocation,
			@Pattern(regexp = "TN-\\d{2}") @Schema(description = "Governorate when no location is given", example = "TN-11") String governorateCode) {
	}

	public record ReportCreatedResponse(UUID id, ReportStatus status, LocationPrecision locationPrecision,
			AreaDto governorate, Instant createdAt) {
	}

	@Schema(description = "Anonymised public view of one report. Free text is withheld until moderation exists.")
	public record ReportCardDto(UUID id, String incidentType, Instant occurredAt, AreaDto governorate,
			LatLon location, LocationPrecision locationPrecision, Instant createdAt) {
	}

	@Schema(description = "One of the caller's own reports, as submitted (only ever shown to its author).")
	public record OwnReportDto(UUID id, String incidentType, ReportStatus status, Instant occurredAt,
			Instant createdAt, String taxiNumber, String plate, String description, AreaDto governorate,
			LatLon location, LocationPrecision locationPrecision) {
	}

	public record OwnReportPage(List<OwnReportDto> items, int page, int size, long totalItems) {
	}

	// --- GeoJSON ---------------------------------------------------------------------

	public record PointGeometry(String type, double[] coordinates) {
		static PointGeometry of(double lon, double lat) {
			return new PointGeometry("Point", new double[] { lon, lat });
		}
	}

	public record Feature(String type, PointGeometry geometry, Map<String, Object> properties) {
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
}
