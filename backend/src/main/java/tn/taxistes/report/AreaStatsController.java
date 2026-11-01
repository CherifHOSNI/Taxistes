package tn.taxistes.report;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.taxistes.geo.AdminAreaLevel;
import tn.taxistes.geo.BoundingBox;
import tn.taxistes.report.ReportDtos.AreaStatsResponse;
import tn.taxistes.report.ReportDtos.TimeStats;

@RestController
@RequestMapping("/api/v1/stats")
@Tag(name = "Reports")
class AreaStatsController {

	private final ReportService service;
	private final TimeStatsService timeStats;

	AreaStatsController(ReportService service, TimeStatsService timeStats) {
		this.service = service;
		this.timeStats = timeStats;
	}

	@GetMapping("/areas")
	@Operation(summary = "Published reports counted per area, for a shaded map",
			description = "Unlike the point endpoints this includes AREA reports, counted in the picked area and "
					+ "its ancestors. Polygons come from GET /areas/bundle.")
	AreaStatsResponse areaStats(
			@Parameter(description = "GOVERNORATE, DELEGATION or MUNICIPALITY") @RequestParam(defaultValue = "DELEGATION") AdminAreaLevel level,
			@Parameter(description = "west,south,east,north", example = "10.0,36.7,10.4,36.95") @RequestParam(required = false) String bbox,
			@Parameter(description = "Only incidents at or after this instant") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
			@Parameter(description = "Comma-separated incident type codes") @RequestParam(required = false) List<String> types,
			Locale locale) {
		return service.areaStats(level, bbox == null ? null : BoundingBox.parse(bbox), since, types, locale);
	}

	@GetMapping("/times")
	@Operation(summary = "When problems happen in a zone",
			description = "Published problem reports of the last 12 months by weekday and 3-hour slot, in Tunis time, for "
					+ "the whole country or one governorate, delegation or municipality. Never per taxi; counts below "
					+ "minCount are null. Includes AREA reports, counted in their area and its ancestors.")
	TimeStats timeStats(
			@Parameter(description = "Area code (GOVERNORATE, DELEGATION or MUNICIPALITY); none for all of Tunisia",
					example = "TN-11") @RequestParam(required = false) String area,
			Locale locale) {
		return timeStats.timeStats(area, locale);
	}
}
