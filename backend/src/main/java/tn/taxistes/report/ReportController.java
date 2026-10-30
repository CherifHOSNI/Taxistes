package tn.taxistes.report;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import tn.taxistes.attestation.AttestationResult;
import tn.taxistes.attestation.AttestationService;
import tn.taxistes.geo.BoundingBox;
import tn.taxistes.report.ReportDtos.CreateReportRequest;
import tn.taxistes.report.ReportDtos.FeatureCollection;
import tn.taxistes.report.ReportDtos.HeatmapResponse;
import tn.taxistes.report.ReportDtos.ReportCardDto;
import tn.taxistes.report.ReportDtos.ReportCreatedResponse;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports", description = "Submit and browse incident reports (public, anonymous)")
class ReportController {

	static final int DEFAULT_LIMIT = 500;
	static final int MAX_LIMIT = 2000;

	private final ReportService service;
	private final AttestationService attestations;

	ReportController(ReportService service, AttestationService attestations) {
		this.service = service;
		this.attestations = attestations;
	}

	@PostMapping
	@Operation(summary = "Submit a report",
			description = "No account needed. If a bearer token is present the report is linked to that "
					+ "pseudonymous account so the user can see or withdraw it later. Attested with one of "
					+ "`X-Play-Integrity`, `X-App-Attest-Key` + `X-App-Attest[-Attestation]` or `X-Turnstile-Token`, "
					+ "each bound to the SHA-256 of the exact body. Only app-attested reports are published "
					+ "immediately; the others start as PENDING.")
	@ApiResponse(responseCode = "201", description = "Created")
	@ApiResponse(responseCode = "400", description = "Validation error (problem+json)")
	@ApiResponse(responseCode = "403", description = "Attestation missing or rejected (`attestation.*`)")
	@ApiResponse(responseCode = "429", description = "Too many reports from this device or network")
	@ApiResponse(responseCode = "503", description = "The attestation service is unreachable; retry after Retry-After")
	ResponseEntity<ReportCreatedResponse> create(
			@Valid @RequestBody CreateReportRequest body,
			HttpServletRequest request,
			@Parameter(description = "Random id generated once per app install") @RequestHeader(value = "X-Install-Id", required = false) String installId,
			@Parameter(description = "IOS | ANDROID | WEB") @RequestHeader(value = "X-Client-Platform", required = false) String platform,
			@AuthenticationPrincipal Jwt jwt,
			Locale locale) {
		AttestationResult attestation = attestations.verify(request);
		UUID userId = jwt == null ? null : UUID.fromString(jwt.getSubject());
		ReportCreatedResponse created = service.create(body,
				new ReportService.Context(userId, installId, ClientPlatform.fromHeader(platform), locale, attestation));
		URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").build(created.id());
		return ResponseEntity.created(location).body(created);
	}

	@GetMapping
	@Operation(summary = "Published reports inside a bounding box as GeoJSON",
			description = "Coordinates are snapped to a ~100 m grid. Use for clustered markers.")
	FeatureCollection inBox(
			@Parameter(description = "west,south,east,north", example = "10.0,36.7,10.4,36.95") @RequestParam String bbox,
			@Parameter(description = "Only incidents at or after this instant") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
			@Parameter(description = "Comma-separated incident type codes") @RequestParam(required = false) List<String> types,
			@RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit) {
		return service.mapFeatures(BoundingBox.parse(bbox), since, types, Math.clamp(limit, 1, MAX_LIMIT));
	}

	@GetMapping("/heatmap")
	@Operation(summary = "Report density grid inside a bounding box",
			description = "Cell size follows `zoom` (1/16 of a tile) but never goes below the privacy grid.")
	HeatmapResponse heatmap(
			@Parameter(description = "west,south,east,north", example = "10.0,36.7,10.4,36.95") @RequestParam String bbox,
			@RequestParam(defaultValue = "10") int zoom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
			@RequestParam(required = false) List<String> types) {
		return service.heatmap(BoundingBox.parse(bbox), Math.clamp(zoom, 0, 20), since, types);
	}

	@GetMapping("/{id}")
	@Operation(summary = "Anonymised card for one published report")
	@ApiResponse(responseCode = "404", description = "Unknown or not published")
	ReportCardDto card(@PathVariable UUID id, Locale locale) {
		return service.card(id, locale);
	}
}
