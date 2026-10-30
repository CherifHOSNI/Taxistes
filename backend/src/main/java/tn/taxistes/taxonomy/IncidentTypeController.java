package tn.taxistes.taxonomy;

import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.taxistes.common.ApiException;

@RestController
@RequestMapping("/api/v1/incident-types")
@Tag(name = "Taxonomy", description = "Incident categories (public)")
class IncidentTypeController {

	private final IncidentTypeService service;

	IncidentTypeController(IncidentTypeService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "List active incident types", description = "Labels follow `Accept-Language` (en, fr, ar-TN).")
	List<IncidentTypeDto> incidentTypes(
			@Parameter(description = "NEGATIVE (default, the problems), POSITIVE (praise) or ALL")
			@RequestParam(defaultValue = "NEGATIVE") String polarity,
			Locale locale) {
		// NEGATIVE by default: app versions that predate positive reports keep listing problems only
		return service.listActive(locale, "ALL".equalsIgnoreCase(polarity) ? null : parse(polarity));
	}

	private static Polarity parse(String polarity) {
		try {
			return Polarity.valueOf(polarity.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "taxonomy.polarity.unknown", polarity);
		}
	}
}
