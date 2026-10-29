package tn.taxistes.geo;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.taxistes.geo.AreaDtos.AreaBundle;
import tn.taxistes.geo.AreaDtos.AreaDetailDto;
import tn.taxistes.geo.AreaDtos.AreaItemDto;

@RestController
@RequestMapping("/api/v1/areas")
@Tag(name = "Areas", description = "Gazetteer: governorates, délégations, municipalités and quartiers (public)")
class AreaController {

	static final int MAX_LIMIT = 50;

	private final AreaService service;

	AreaController(AreaService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "List or search administrative areas",
			description = """
					Named in the `Accept-Language` language.
					* `q` (2 characters or more): typeahead in English, French and Arabic, best matches first. \
					Accents, Arabic letter variants and tashkeel are ignored.
					* otherwise `parent`: the children of that area (e.g. the délégations and municipalités of TN-11), \
					sorted by name;
					* otherwise every area of `level` (default `GOVERNORATE`), sorted by name.""")
	List<AreaItemDto> areas(
			@Parameter(description = "Only this level") @RequestParam(required = false) AdminAreaLevel level,
			@Parameter(description = "Only children of this area code", example = "TN-11") @RequestParam(required = false) String parent,
			@Parameter(description = "Search text", example = "menzah") @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "20") int limit,
			Locale locale) {
		return service.list(level, parent, q, Math.clamp(limit, 1, MAX_LIMIT), locale);
	}

	@GetMapping("/bundle")
	@Operation(summary = "The whole gazetteer for on-device lookups",
			description = """
					About 2.6 MB of JSON, 650 kB gzipped. Changes only with a new data release: send the ETag \
					back as `If-None-Match` and expect `304`. The apps resolve a GPS fix with it, so AREA reports \
					never send coordinates. To match the server exactly, resolve a point as follows:
					1. délégation and municipality: the polygon of that level containing the point, the smallest \
					(planar area in degrees, then code) if several do; the governorate is the délégation's;
					2. quartier: the smallest quartier polygon containing the point, otherwise the nearest point-only \
					quartier of the same municipality within 1500 m (spherical distance, R = 6 371 008.8 m, the WGS84 mean radius);
					3. the report's area is the finest of quartier, municipality, délégation, governorate.""")
	@ApiResponse(responseCode = "200", description = "The bundle")
	@ApiResponse(responseCode = "304", description = "Unchanged since the ETag sent in If-None-Match")
	ResponseEntity<AreaBundle> bundle(WebRequest request) {
		// weak: Tomcat refuses to gzip a response with a strong ETag, and this one is 2.6 MB
		String etag = "W/\"" + service.bundleVersion() + "\"";
		if (request.checkNotModified(etag)) {
			return null;
		}
		return ResponseEntity.ok()
				.eTag(etag)
				.cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
				.body(service.bundle());
	}

	@GetMapping("/{code}")
	@Operation(summary = "One area and its ancestors")
	@ApiResponse(responseCode = "200", description = "The area")
	@ApiResponse(responseCode = "404", description = "Unknown area code")
	AreaDetailDto area(@PathVariable String code, Locale locale) {
		return service.detail(code, locale);
	}
}
