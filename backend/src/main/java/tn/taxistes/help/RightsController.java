package tn.taxistes.help;

import java.util.Locale;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/rights")
@Tag(name = "Help", description = "Passenger help (public)")
class RightsController {

	private final RightsService service;

	RightsController(RightsService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "Passengers' rights",
			description = "General information, in `Accept-Language` (en, fr, ar-TN). 404 while the text awaits legal review in production.")
	RightsDto rights(Locale locale) {
		return service.rights(locale);
	}
}
