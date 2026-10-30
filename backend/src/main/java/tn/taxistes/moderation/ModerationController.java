package tn.taxistes.moderation;

import java.util.Locale;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import tn.taxistes.moderation.ModerationDtos.ModerationActionRequest;
import tn.taxistes.moderation.ModerationDtos.ModerationReportDto;
import tn.taxistes.moderation.ModerationDtos.ModerationStats;
import tn.taxistes.moderation.ModerationDtos.Queue;
import tn.taxistes.moderation.ModerationDtos.QueuePage;
import tn.taxistes.report.ClientPlatform;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Moderation", description = "Review queue for staff (MODERATOR or ADMIN)")
class ModerationController {

	static final int MAX_PAGE_SIZE = 100;

	private final ModerationService moderation;

	ModerationController(ModerationService moderation) {
		this.moderation = moderation;
	}

	@GetMapping("/reports")
	@Operation(summary = "Reports to review")
	QueuePage queue(@RequestParam(defaultValue = "PENDING") Queue queue,
			@RequestParam(required = false) ClientPlatform platform,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size,
			Locale locale) {
		return moderation.queue(queue, platform, Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE), locale);
	}

	@GetMapping("/reports/{id}")
	@Operation(summary = "Everything about one report, with its flags and moderation history")
	@ApiResponse(responseCode = "404", description = "Unknown or withdrawn by its author")
	ModerationReportDto detail(@PathVariable UUID id, Locale locale) {
		return moderation.detail(id, locale);
	}

	@PostMapping("/reports/{id}/actions")
	@Operation(summary = "Publish, hide or remove a report, or dismiss its flags",
			description = "PUBLISH: PENDING or HIDDEN → PUBLISHED. HIDE: PENDING or PUBLISHED → HIDDEN. "
					+ "REMOVE: anything but WITHDRAWN → REMOVED (final). Open flags are upheld by HIDE and REMOVE, "
					+ "dismissed otherwise.")
	@ApiResponse(responseCode = "400", description = "Action not allowed from the current status")
	@ApiResponse(responseCode = "404", description = "Unknown or withdrawn by its author")
	@ApiResponse(responseCode = "409", description = "The status changed since expectedStatus was read")
	ModerationReportDto act(@PathVariable UUID id, @Valid @RequestBody ModerationActionRequest body,
			@AuthenticationPrincipal Jwt jwt, Locale locale) {
		return moderation.act(id, body.action(), body.expectedStatus(), body.note(), UUID.fromString(jwt.getSubject()),
				locale);
	}

	@GetMapping("/stats")
	@Operation(summary = "Queue sizes")
	ModerationStats stats() {
		return moderation.stats();
	}
}
