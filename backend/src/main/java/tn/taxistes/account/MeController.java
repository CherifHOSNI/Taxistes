package tn.taxistes.account;

import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import tn.taxistes.account.AccountDtos.IdentityDocumentRequest;
import tn.taxistes.account.AccountDtos.DeviceList;
import tn.taxistes.account.AccountDtos.EmailConfirmRequest;
import tn.taxistes.account.AccountDtos.EmailRequest;
import tn.taxistes.account.AccountDtos.MeResponse;
import tn.taxistes.account.AccountDtos.RecoveryCodeResponse;
import tn.taxistes.account.AccountDtos.UpdateMeRequest;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Me", description = "The signed-in pseudonymous account")
@SecurityRequirement(name = "bearer")
class MeController {

	private final AccountService accounts;

	MeController(AccountService accounts) {
		this.accounts = accounts;
	}

	@GetMapping
	@Operation(summary = "My profile", description = "The pseudonym is rendered in the Accept-Language language.")
	MeResponse me(@AuthenticationPrincipal Jwt jwt, Locale locale) {
		return accounts.me(userId(jwt), locale);
	}

	@PatchMapping
	@Operation(summary = "Change my preferred language or draw a new pseudonym")
	MeResponse update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateMeRequest body, Locale locale) {
		return accounts.update(userId(jwt), body, locale);
	}

	@DeleteMapping
	@Operation(summary = "Erase my account",
			description = "Devices, tokens, pseudonym and recovery data are deleted. My reports stay on the map "
					+ "without any link to me, unless withdrawReports=true.")
	@ApiResponse(responseCode = "204", description = "Erased")
	ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "Also withdraw all my reports") @RequestParam(defaultValue = "false") boolean withdrawReports) {
		accounts.delete(userId(jwt), withdrawReports);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/devices")
	@Operation(summary = "Devices signed in to my account")
	DeviceList devices(@AuthenticationPrincipal Jwt jwt) {
		return accounts.devices(userId(jwt), UUID.fromString(jwt.getClaimAsString(TokenService.DEVICE_CLAIM)));
	}

	@DeleteMapping("/devices/{id}")
	@Operation(summary = "Sign a device out for good (lost or sold phone)")
	@ApiResponse(responseCode = "204", description = "Revoked")
	ResponseEntity<Void> revokeDevice(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		accounts.revokeDevice(userId(jwt), id);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/recovery-code")
	@Operation(summary = "Issue a new recovery code (shown once; the old one stops working)")
	RecoveryCodeResponse newRecoveryCode(@AuthenticationPrincipal Jwt jwt) {
		return accounts.newRecoveryCode(userId(jwt));
	}

	@PostMapping("/recovery/email")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@Operation(summary = "Optional recovery e-mail, step 1: send a verification code to the address")
	@ApiResponse(responseCode = "503", description = "E-mail recovery is not configured on this server")
	void startEmail(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EmailRequest body, Locale locale) {
		accounts.startEmailVerification(userId(jwt), body.email(), locale);
	}

	@PostMapping("/recovery/email/confirm")
	@Operation(summary = "Optional recovery e-mail, step 2: confirm the code; the address is stored encrypted")
	@ApiResponse(responseCode = "400", description = "Wrong or expired code")
	@ApiResponse(responseCode = "409", description = "Address already used by another account")
	MeResponse confirmEmail(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EmailConfirmRequest body,
			Locale locale) {
		return accounts.confirmEmail(userId(jwt), body.email(), body.code(), locale);
	}

	@DeleteMapping("/recovery/email")
	@Operation(summary = "Forget my recovery e-mail")
	@ApiResponse(responseCode = "204", description = "Removed")
	ResponseEntity<Void> removeEmail(@AuthenticationPrincipal Jwt jwt) {
		accounts.removeEmail(userId(jwt));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/identity-document")
	@Operation(summary = "Declare an identity document (CIN or student card) to make my reports more credible",
			description = "Only a keyed hash of the number is stored: it is never shown again and is not verified. "
					+ "One document can back one account only. Replaces any previous document.")
	@ApiResponse(responseCode = "400", description = "Malformed number")
	@ApiResponse(responseCode = "409", description = "Document already declared by another account")
	MeResponse declareIdentityDocument(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody IdentityDocumentRequest body,
			Locale locale) {
		return accounts.declareIdentityDocument(userId(jwt), body, locale);
	}

	@DeleteMapping("/identity-document")
	@Operation(summary = "Forget my identity document")
	@ApiResponse(responseCode = "204", description = "Removed")
	ResponseEntity<Void> removeIdentityDocument(@AuthenticationPrincipal Jwt jwt) {
		accounts.removeIdentityDocument(userId(jwt));
		return ResponseEntity.noContent().build();
	}

	private static UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
