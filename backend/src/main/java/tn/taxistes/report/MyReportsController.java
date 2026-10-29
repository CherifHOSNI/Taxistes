package tn.taxistes.report;

import java.util.Locale;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.taxistes.report.ReportDtos.OwnReportPage;

@RestController
@RequestMapping("/api/v1/me/reports")
@Tag(name = "My reports", description = "Reports filed while signed in (author only)")
@SecurityRequirement(name = "bearer")
class MyReportsController {

	static final int MAX_PAGE_SIZE = 100;

	private final ReportService service;

	MyReportsController(ReportService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "My reports, newest first, exactly as I submitted them")
	OwnReportPage myReports(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, Locale locale) {
		return service.ownReports(UUID.fromString(jwt.getSubject()), Math.max(page, 0),
				Math.clamp(size, 1, MAX_PAGE_SIZE), locale);
	}

	@DeleteMapping("/{id}")
	@Operation(summary = "Withdraw one of my reports",
			description = "It leaves the map and the taxi statistics. Idempotent.")
	@ApiResponse(responseCode = "204", description = "Withdrawn")
	@ApiResponse(responseCode = "404", description = "Not one of my reports")
	ResponseEntity<Void> withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		service.withdraw(UUID.fromString(jwt.getSubject()), id);
		return ResponseEntity.noContent().build();
	}
}
