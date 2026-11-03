package tn.taxistes.evidence;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import tn.taxistes.evidence.EvidenceDtos.EvidenceAccessPage;
import tn.taxistes.evidence.EvidenceDtos.EvidenceDto;
import tn.taxistes.evidence.EvidenceDtos.RejectEvidenceRequest;
import tn.taxistes.evidence.EvidenceDtos.VerifiedReportDto;
import tn.taxistes.evidence.EvidenceDtos.VerifiedReportPage;
import tn.taxistes.moderation.StaffRole;

@RestController
@RequestMapping("/api/v1/admin/evidence")
@Tag(name = "Evidence (staff)", description = "Evidence for verified profiles (VERIFIED) and its review (MODERATOR)")
class EvidenceAdminController {

	static final int MAX_PAGE_SIZE = 100;

	private final EvidenceService evidence;

	EvidenceAdminController(EvidenceService evidence) {
		this.evidence = evidence;
	}

	@GetMapping("/reports")
	@Operation(summary = "Published reports with accepted evidence, latest first (VERIFIED)")
	VerifiedReportPage reports(@RequestParam(required = false) String plate,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, Locale locale) {
		return evidence.verifiedReports(plate, Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE), locale);
	}

	@GetMapping("/reports/{id}")
	@Operation(summary = "One published report and its accepted evidence (VERIFIED)")
	@ApiResponse(responseCode = "404", description = "Unknown, not published, or without accepted evidence")
	VerifiedReportDto report(@PathVariable UUID id, Locale locale) {
		return evidence.verifiedReport(id, locale);
	}

	@GetMapping("/{id}/content")
	@Operation(summary = "The bytes of one file (VERIFIED: accepted files of published reports only)",
			description = "Every call is recorded in the access log. Sent as an attachment, never cached.")
	@ApiResponse(responseCode = "200", description = "The file, decrypted")
	@ApiResponse(responseCode = "404", description = "Unknown, or not visible to this account")
	ResponseEntity<InputStreamResource> content(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt)
			throws IOException {
		EvidenceService.Content file = evidence.open(id, UUID.fromString(jwt.getSubject()), role(jwt));
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(file.mediaType()))
				.contentLength(file.size())
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.filename()).build().toString())
				.header("X-Content-Type-Options", "nosniff")
				.header("Content-Security-Policy", "default-src 'none'; sandbox")
				.body(new InputStreamResource(file.stream()));
	}

	@PostMapping("/{id}/accept")
	@Operation(summary = "Accept a file: verified profiles can see it once its report is published (MODERATOR)")
	@ApiResponse(responseCode = "404", description = "Unknown file")
	EvidenceDto accept(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return evidence.accept(id, UUID.fromString(jwt.getSubject()));
	}

	@PostMapping("/{id}/reject")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Reject a file: it is detached and deleted (MODERATOR)")
	@ApiResponse(responseCode = "404", description = "Unknown file")
	void reject(@PathVariable UUID id, @Valid @RequestBody(required = false) RejectEvidenceRequest body,
			@AuthenticationPrincipal Jwt jwt) {
		evidence.reject(id, UUID.fromString(jwt.getSubject()), body == null ? null : body.note());
	}

	@GetMapping("/access-log")
	@Operation(summary = "Who opened which file, latest first (ADMIN)")
	EvidenceAccessPage accessLog(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size) {
		return evidence.accessLog(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
	}

	private static StaffRole role(Jwt jwt) {
		return StaffRole.valueOf(jwt.getClaimAsString("role"));
	}
}
