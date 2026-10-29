package tn.taxistes.geo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

@Schema(description = "WGS84 coordinates")
public record LatLon(
		@NotNull @DecimalMin("-90") @DecimalMax("90") @Schema(example = "36.8065") Double lat,
		@NotNull @DecimalMin("-180") @DecimalMax("180") @Schema(example = "10.1815") Double lon) {
}
