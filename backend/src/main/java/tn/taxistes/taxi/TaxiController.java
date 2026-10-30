package tn.taxistes.taxi;

import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/taxis")
@Tag(name = "Taxis", description = "Aggregated history per vehicle (public summary)")
class TaxiController {

	record LookupResponse(List<TaxiSummaryDto> matches) {
	}

	private final TaxiService service;

	TaxiController(TaxiService service) {
		this.service = service;
	}

	@GetMapping("/lookup")
	@Operation(summary = "Look up a taxi by plate or number",
			description = "Provide `plate` **or** `number`. Numbers repeat between governorates, so a "
					+ "number alone may return several matches; add `governorate` (TN-xx) to narrow. A taxi appears "
					+ "only from 3 published reports sent from 2 different devices; below that it is not "
					+ "returned at all, exactly like a taxi nobody reported.")
	LookupResponse lookup(
			@Parameter(example = "123 TU 4567") @RequestParam(required = false) String plate,
			@Parameter(example = "42") @RequestParam(required = false) String number,
			@Parameter(example = "TN-11") @RequestParam(required = false) String governorate,
			Locale locale) {
		return new LookupResponse(service.lookup(plate, number, governorate, locale));
	}
}
