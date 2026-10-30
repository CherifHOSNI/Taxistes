package tn.taxistes.account;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tn.taxistes.report.ClientPlatform;

/** Request/response shapes of the identity API. */
public final class AccountDtos {

	private AccountDtos() {
	}

	// --- auth ------------------------------------------------------------------------

	@Schema(description = "Single-use nonce to sign as UTF-8 \"taxistes-auth-v1:\" + challenge with the device key "
			+ "(ECDSA P-256 / SHA-256).")
	public record ChallengeResponse(String challenge, Instant expiresAt) {
	}

	@Schema(description = "Proof that the caller holds the device private key.")
	public record KeyProof(
			@NotBlank @Size(max = 1024) @Schema(description = "EC P-256 public key as a JWK (no private part)",
					example = "{\"kty\":\"EC\",\"crv\":\"P-256\",\"x\":\"…\",\"y\":\"…\"}") String publicKeyJwk,
			@NotBlank @Size(max = 64) String challenge,
			@NotBlank @Size(max = 200) @Schema(description = "base64url ECDSA signature, raw r||s or DER") String signature) {
	}

	public record RegisterRequest(
			@NotNull @Valid KeyProof key,
			@NotNull ClientPlatform platform,
			@Pattern(regexp = "en|fr|ar-TN") @Schema(description = "Defaults to Accept-Language") String locale) {
	}

	public record LoginRequest(
			@NotNull UUID deviceId,
			@NotBlank @Size(max = 64) String challenge,
			@NotBlank @Size(max = 200) String signature) {
	}

	public record RefreshRequest(@NotBlank @Size(max = 128) String refreshToken) {
	}

	@Schema(description = "Exactly one of recoveryCode, or email + emailCode.")
	public record RecoverRequest(
			@Size(max = 64) String recoveryCode,
			@Email @Size(max = 254) String email,
			@Size(max = 16) String emailCode,
			@NotNull @Valid KeyProof key,
			@NotNull ClientPlatform platform) {
	}

	public record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {
	}

	public record EmailConfirmRequest(@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 16) String code) {
	}

	@Schema(description = "A signed-in device. recoveryCode is only present when a new one was just issued: "
			+ "show it once and never store it on the server side.")
	public record AuthSession(
			UUID userId,
			UUID deviceId,
			@Schema(example = "Relaxed_Jasmine_42") String pseudonym,
			@Schema(example = "7K3QP-M2X9A-0RZ4T-H8WVN") String recoveryCode,
			String tokenType,
			String accessToken,
			Instant accessTokenExpiresAt,
			String refreshToken,
			Instant refreshTokenExpiresAt) {
	}

	public record TokenResponse(String tokenType, String accessToken, Instant accessTokenExpiresAt,
			String refreshToken, Instant refreshTokenExpiresAt) {

		static TokenResponse of(TokenService.Tokens t) {
			return new TokenResponse("Bearer", t.accessToken(), t.accessTokenExpiresAt(), t.refreshToken(),
					t.refreshTokenExpiresAt());
		}
	}

	// --- me --------------------------------------------------------------------------

	public record RecoveryStatus(boolean recoveryCode,
			@Schema(description = "Masked, e.g. c***@gmail.com; null when none") String email,
			boolean emailRecoveryAvailable) {
	}

	public record MeResponse(UUID id, String pseudonym,
			@Schema(description = "true when the user chose the pseudonym, false when it was generated") boolean customPseudonym,
			String locale, Instant createdAt, RecoveryStatus recovery,
			@Schema(description = "The declared identity document, if any (never its number)") IdentityDocumentStatus identityDocument) {
	}

	public enum IdentityDocumentType {
		CIN, STUDENT_CARD
	}

	@Schema(description = "An identity document declared to make my reports more credible. Only a hash of the number "
			+ "is kept; it is not verified.")
	public record IdentityDocumentStatus(IdentityDocumentType type, Instant declaredAt) {
	}

	public record IdentityDocumentRequest(@NotNull IdentityDocumentType type,
			@NotBlank @Size(max = 32) @Schema(description = "CIN: 8 digits. Student card: 4 to 20 letters or digits") String number) {
	}

	public record UpdateMeRequest(
			@Pattern(regexp = "en|fr|ar-TN") String locale,
			@Schema(description = "true: draw a new random pseudonym (and forget the chosen one)") Boolean regeneratePseudonym,
			@Size(max = 64) @Schema(description = "A public pseudonym of my choice: 3 to 24 letters, digits or _ . - ' "
					+ "(spaces become _), at most 4 digits, no insult. Blank: back to the generated one.",
					example = "Yasmine_de_Bizerte")
			String pseudonym) {
	}

	public record DeviceDto(UUID id, ClientPlatform platform, Instant createdAt,
			@Schema(description = "Day precision") Instant lastUsedAt, boolean current) {
	}

	public record DeviceList(List<DeviceDto> devices) {
	}

	public record RecoveryCodeResponse(String recoveryCode) {
	}
}
