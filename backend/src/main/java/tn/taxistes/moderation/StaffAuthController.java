package tn.taxistes.moderation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import tn.taxistes.moderation.ModerationDtos.CompleteSetupRequest;
import tn.taxistes.moderation.ModerationDtos.SetupTokenRequest;
import tn.taxistes.moderation.ModerationDtos.StaffDto;
import tn.taxistes.moderation.ModerationDtos.StaffLoginRequest;
import tn.taxistes.moderation.ModerationDtos.StaffSession;
import tn.taxistes.moderation.ModerationDtos.TotpEnrolment;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Staff", description = "Moderator and administrator accounts: password + authenticator app (TOTP). "
		+ "Separate from citizen accounts; staff tokens only work under /api/v1/admin.")
class StaffAuthController {

	private final StaffAuthService auth;

	StaffAuthController(StaffAuthService auth) {
		this.auth = auth;
	}

	@PostMapping("/auth/login")
	@Operation(summary = "Sign in with e-mail, password and a TOTP code")
	@ApiResponse(responseCode = "401", description = "Wrong credentials, or account locked, disabled or not set up")
	StaffSession login(@Valid @RequestBody StaffLoginRequest body) {
		return auth.login(body.email(), body.password(), body.code());
	}

	@PostMapping("/auth/setup/start")
	@Operation(summary = "Open a setup link: returns the authenticator secret",
			description = "Calling it again with the same link shows the same secret.")
	@ApiResponse(responseCode = "400", description = "Unknown, used or expired link")
	TotpEnrolment startSetup(@Valid @RequestBody SetupTokenRequest body) {
		return auth.startSetup(body.token());
	}

	@PostMapping("/auth/setup/complete")
	@Operation(summary = "Choose the password and confirm the authenticator with a first code")
	@ApiResponse(responseCode = "400", description = "Unknown, used or expired link, or wrong code")
	StaffSession completeSetup(@Valid @RequestBody CompleteSetupRequest body) {
		return auth.completeSetup(body.token(), body.password(), body.code());
	}

	@PostMapping("/auth/logout")
	@Operation(summary = "Sign out everywhere: every token of this account stops working")
	@ApiResponse(responseCode = "204", description = "Signed out")
	ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt) {
		auth.logout(UUID.fromString(jwt.getSubject()));
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/me")
	@Operation(summary = "The signed-in staff account")
	StaffDto me(@AuthenticationPrincipal Jwt jwt) {
		return auth.get(UUID.fromString(jwt.getSubject()));
	}
}
