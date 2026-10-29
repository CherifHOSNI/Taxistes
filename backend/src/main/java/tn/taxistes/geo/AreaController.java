package tn.taxistes.geo;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.taxistes.common.SupportedLocales;

@RestController
@RequestMapping("/api/v1/areas")
@Tag(name = "Areas", description = "Administrative areas (public)")
class AreaController {

	private final AdminAreaRepository areas;

	AreaController(AdminAreaRepository areas) {
		this.areas = areas;
	}

	@GetMapping
	@Operation(summary = "List administrative areas of one level",
			description = "Named in the `Accept-Language` language and sorted by that name. Only `GOVERNORATE` is loaded today.")
	List<AreaDto> list(@Parameter(description = "Area level") @RequestParam(defaultValue = "GOVERNORATE") AdminAreaLevel level,
			Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		Collator collator = Collator.getInstance(Locale.forLanguageTag(lang));
		return areas.findByLevel(level).stream()
				.map(area -> AreaDto.of(area, lang))
				.sorted(Comparator.comparing(AreaDto::name, collator))
				.toList();
	}
}
