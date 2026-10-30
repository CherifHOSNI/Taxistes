package tn.taxistes.account;

import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import tn.taxistes.account.AccountDtos.AuthSession;
import tn.taxistes.account.AccountDtos.ChallengeResponse;
import tn.taxistes.account.AccountDtos.EmailRequest;
import tn.taxistes.account.AccountDtos.LoginRequest;
import tn.taxistes.account.AccountDtos.RecoverRequest;
import tn.taxistes.account.AccountDtos.RefreshRequest;
import tn.taxistes.account.AccountDtos.RegisterRequest;
import tn.taxistes.account.AccountDtos.TokenResponse;
import tn.taxistes.attestation.AttestationService;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = """
		Anonymous device accounts. The device keeps an EC P-256 private key (Secure Enclave, Android \
		Keystore or a non-extractable WebCrypto key) and proves possession by signing a fresh challenge. \
		No password, phone number or name is ever asked.""")
class AuthController {

	private final AuthService auth;
	private final AttestationService attestations;

	AuthController(AuthService auth, AttestationService attestations) {
		this.auth = auth;
		this.attestations = attestations;
	}

	@PostMapping("/challenge")
	@Operation(summary = "Get a single-use nonce to sign (valid 2 minutes)")
	ChallengeResponse challenge() {
		return auth.challenge();
	}

	@PostMapping("/device/register")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Create an account for this device key",
			description = "Returns tokens, a random pseudonym and the **recovery code, shown only this once**. "
					+ "Attested like `POST /reports`.")
	@ApiResponse(responseCode = "401", description = "Challenge expired/unknown or bad signature")
	@ApiResponse(responseCode = "403", description = "Attestation missing or rejected (`attestation.*`)")
	@ApiResponse(responseCode = "409", description = "This key is already registered")
	@ApiResponse(responseCode = "503", description = "The attestation service is unreachable; retry after Retry-After")
	AuthSession register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request, Locale locale) {
		attestations.verify(request);
		return auth.register(body, locale);
	}

	@PostMapping("/device/login")
	@Operation(summary = "Sign in with a registered device key")
	@ApiResponse(responseCode = "401", description = "Unknown or revoked device, expired challenge or bad signature")
	TokenResponse login(@Valid @RequestBody LoginRequest body) {
		return auth.login(body);
	}

	@PostMapping("/refresh")
	@Operation(summary = "Rotate the refresh token",
			description = "The presented token stops working. Re-using an old token signs the device out.")
	@ApiResponse(responseCode = "401", description = "Unknown, expired or already used refresh token")
	TokenResponse refresh(@Valid @RequestBody RefreshRequest body) {
		return auth.refresh(body.refreshToken());
	}

	@PostMapping("/logout")
	@Operation(summary = "Revoke a refresh token (always 204)")
	ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest body) {
		auth.logout(body.refreshToken());
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/recover")
	@Operation(summary = "Move an account to this device",
			description = "With the recovery code (a new one is returned) or an e-mailed code. "
					+ "All other devices of the account are signed out.")
	@ApiResponse(responseCode = "400", description = "Wrong or expired code")
	AuthSession recover(@Valid @RequestBody RecoverRequest body, Locale locale) {
		return auth.recover(body, locale);
	}

	@PostMapping("/recover/email")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@Operation(summary = "E-mail a recovery code",
			description = "Always 202: the answer never reveals whether the address is known.")
	@ApiResponse(responseCode = "503", description = "E-mail recovery is not configured on this server")
	void startEmailRecovery(@Valid @RequestBody EmailRequest body, Locale locale) {
		auth.startEmailRecovery(body.email(), locale);
	}
}
