package tn.taxistes.poi;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.taxistes.common.SupportedLocales;
import tools.jackson.databind.ObjectMapper;

/**
 * Points of interest of the map layer (Phase 10): airports, train stations, bus and louage stations, ferry terminals
 * and taxi ranks, extracted from OpenStreetMap by {@code infra/poi/build.sh} into {@code resources/poi/}.
 */
@RestController
@RequestMapping("/api/v1/pois")
@Tag(name = "Areas")
class PoiController {

	enum Kind {
		AIRPORT, TRAIN_STATION, BUS_STATION, FERRY_TERMINAL, TAXI_RANK
	}

	/** The file written by the build, with the names in the three languages. */
	record PoiFile(String version, String attribution, List<PoiRow> pois) {
	}

	record PoiRow(String id, Kind kind, String nameFr, String nameEn, String nameAr, double lat, double lon) {
	}

	@Schema(description = "Points of interest, named in the caller's language")
	record PoiBundle(@Schema(description = "Date of the OpenStreetMap extract", example = "2026-10-29") String version,
			@Schema(example = "© OpenStreetMap contributors (ODbL)") String attribution, List<Poi> pois) {
	}

	record Poi(@Schema(example = "OSM-W94666415") String id, Kind kind,
			@Schema(description = "Null for an unnamed taxi rank") String name, double lat, double lon) {
	}

	private final PoiFile file;

	PoiController(ObjectMapper json) {
		try (InputStream in = new ClassPathResource("poi/tunisia-poi.json").getInputStream()) {
			this.file = json.readValue(in, PoiFile.class);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Missing points of interest", e);
		}
	}

	@GetMapping
	@Operation(summary = "Points of interest for the map layer",
			description = "Names follow `Accept-Language`. Changes only with a new data release: send the ETag back as "
					+ "`If-None-Match` and expect `304`.")
	@ApiResponse(responseCode = "200", description = "The points")
	@ApiResponse(responseCode = "304", description = "Unchanged since the ETag sent in If-None-Match")
	ResponseEntity<PoiBundle> pois(WebRequest request, Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		// weak so Tomcat may gzip it; the language is part of the tag, the names differ
		String etag = "W/\"" + file.version() + "-" + lang + "\"";
		if (request.checkNotModified(etag)) {
			return null;
		}
		List<Poi> pois = file.pois().stream().map(p -> new Poi(p.id(), p.kind(), switch (lang) {
			case "fr" -> p.nameFr();
			case "ar-TN" -> p.nameAr();
			default -> p.nameEn();
		}, p.lat(), p.lon())).toList();
		return ResponseEntity.ok()
				.eTag(etag)
				.cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
				.body(new PoiBundle(file.version(), file.attribution(), pois));
	}
}
