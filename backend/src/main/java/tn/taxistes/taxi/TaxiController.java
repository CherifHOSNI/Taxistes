package tn.taxistes.taxi;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.taxistes.report.ReportDtos.TaxiReportPage;
import tn.taxistes.report.ReportService;
import tn.taxistes.taxonomy.Polarity;

@RestController
@RequestMapping("/api/v1/taxis")
@Tag(name = "Taxis", description = "Aggregated history per vehicle (public summary)")
class TaxiController {

	private static final int MAX_PAGE_SIZE = 50;

	record LookupResponse(List<TaxiSummaryDto> matches) {
	}

	private final TaxiService service;
	private final ReportService reports;

	TaxiController(TaxiService service, ReportService reports) {
		this.service = service;
		this.reports = reports;
	}

	@GetMapping("/lookup")
	@Operation(summary = "Look up a taxi by plate or number",
			description = "Provide `plate` **or** `number`. Numbers repeat between governorates, so a "
					+ "number alone may return several matches; add `governorate` (TN-xx) to narrow. Below the "
					+ "visibility threshold (`taxistes.taxis.min-reports` published reports from "
					+ "`min-distinct-devices` devices) a taxi is not returned at all, exactly like a taxi nobody "
					+ "reported.")
	LookupResponse lookup(
			@Parameter(example = "123 TU 4567") @RequestParam(required = false) String plate,
			@Parameter(example = "42") @RequestParam(required = false) String number,
			@Parameter(example = "TN-11") @RequestParam(required = false) String governorate,
			Locale locale) {
		return new LookupResponse(service.lookup(plate, number, governorate, locale));
	}

	@GetMapping("/{id}/reports")
	@Operation(summary = "Published reports of a taxi",
			description = "The public cards of one taxi's reports, latest first: problems (`NEGATIVE`), praise "
					+ "(`POSITIVE`) or both (`ALL`). 404 below the visibility threshold, like the lookup.")
	TaxiReportPage reports(@PathVariable UUID id,
			@Parameter(description = "NEGATIVE, POSITIVE or ALL") @RequestParam(defaultValue = "ALL") String polarity,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, Locale locale) {
		return reports.taxiReports(id, Polarity.parseFilter(polarity), Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
				locale);
	}

	@GetMapping("/ranking")
	@Operation(summary = "Best and worst taxis",
			description = "Among the taxis above the visibility threshold: `best` has the highest share of "
					+ "positive reports, `worst` the highest share of problems, both weighted by the number of "
					+ "reports (lower bound of the Wilson interval). A taxi is never in both lists.")
	TaxiService.Ranking ranking(
			@Parameter(description = "Taxis per list, 1 to 10") @RequestParam(defaultValue = "3") int limit,
			Locale locale) {
		return service.ranking(Math.clamp(limit, 1, TaxiService.MAX_RANKING), locale);
	}
}
