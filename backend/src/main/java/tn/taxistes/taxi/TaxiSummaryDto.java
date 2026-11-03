package tn.taxistes.taxi;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import tn.taxistes.geo.AreaDto;
import tn.taxistes.taxonomy.VehicleKind;

@Schema(description = "Published-report summary for one taxi. Never contains driver or reporter data.")
public record TaxiSummaryDto(
		UUID id,
		@Schema(example = "123TU4567") String plate,
		@Schema(example = "42") String taxiNumber,
		@Schema(description = "The kind of vehicle most of its reports give") VehicleKind vehicleKind,
		AreaDto governorate,
		long totalReports,
		@Schema(description = "Reports praising the taxi (positive types)") long positiveReports,
		@Schema(description = "Reports of a problem (negative types)") long negativeReports,
		@Schema(description = "Published reports per reliability level") ReliabilityCounts reliability,
		@Schema(description = "Share of positive reports (0 to 1) where a report weighs 1, 2 or 3 by its reliability")
		double weightedPositiveShare,
		@Schema(description = "Report count per incident type code") Map<String, Long> byIncidentType,
		@Schema(description = "\"Liked by passengers\" badge: enough praise from several devices over the last 12 "
				+ "months, a high reliability-weighted positive share, and no serious problem reported in that time")
		boolean liked,
		Instant firstReportedAt,
		Instant lastReportedAt) {

	public record ReliabilityCounts(long low, long medium, long high) {
	}
}
