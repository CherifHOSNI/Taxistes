package tn.taxistes.moderation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import tn.taxistes.attestation.AttestationService;
import tn.taxistes.moderation.ModerationDtos.FlagRequest;

@RestController
@Tag(name = "Reports")
class FlagController {

	private final FlagService flags;
	private final AttestationService attestations;

	FlagController(FlagService flags, AttestationService attestations) {
		this.flags = flags;
		this.attestations = attestations;
	}

	@PostMapping("/api/v1/reports/{id}/flag")
	@Operation(summary = "Flag a published report for moderators",
			description = "Needs an account. Attested like `POST /reports`. Always 204, also when this account "
					+ "already flagged the report.")
	@ApiResponse(responseCode = "204", description = "Flag recorded")
	@ApiResponse(responseCode = "403", description = "Attestation missing or rejected (`attestation.*`)")
	@ApiResponse(responseCode = "404", description = "Unknown or not published")
	ResponseEntity<Void> flag(@PathVariable UUID id, @Valid @RequestBody FlagRequest body, HttpServletRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		attestations.verify(request);
		flags.flag(id, UUID.fromString(jwt.getSubject()), body);
		return ResponseEntity.noContent().build();
	}
}
