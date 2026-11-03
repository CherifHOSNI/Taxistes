package tn.taxistes.taxonomy;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "An incident category, labelled in the caller's language")
public record IncidentTypeDto(
		@Schema(example = "REFUSED_TO_STOP") String code,
		@Schema(description = "1 (minor) to 5 (severe); always 1 for positive types", example = "2") int severity,
		@Schema(description = "NEGATIVE: a problem. POSITIVE: praise for a good taxi") Polarity polarity,
		@Schema(example = "Refused to stop") String label,
		@Schema(example = "The taxi was free but did not stop for you.") String description,
		@Schema(description = "The kinds of vehicle this type applies to; the report form offers only those")
		List<VehicleKind> vehicleKinds) {
}
