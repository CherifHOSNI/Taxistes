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

@RestController
@RequestMapping("/api/v1/stats")
@Tag(name = "Reports")
class AreaStatsController {

	private final ReportService service;

	AreaStatsController(ReportService service) {
		this.service = service;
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
}
