package tn.taxistes.taxonomy;

import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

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
	List<IncidentTypeDto> incidentTypes(Locale locale) {
		return service.listActive(locale);
	}
}
