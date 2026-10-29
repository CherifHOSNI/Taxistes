package tn.taxistes.account;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.account.AccountDtos.AuthSession;
import tn.taxistes.account.AccountDtos.ChallengeResponse;
import tn.taxistes.account.AccountDtos.KeyProof;
import tn.taxistes.account.AccountDtos.LoginRequest;
import tn.taxistes.account.AccountDtos.RecoverRequest;
import tn.taxistes.account.AccountDtos.RegisterRequest;
import tn.taxistes.account.AccountDtos.TokenResponse;
import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.security.Hashing;

/**
 * Device-key sign-up, login and recovery. No password, phone or name is ever involved:
 * an account is a pseudonym plus the public keys of the devices that may act for it.
 */
@Service
public class AuthService {

	static final int EMAIL_CODE_MAX_ATTEMPTS = 5;
	private static final Duration EMAIL_RESEND_INTERVAL = Duration.ofMinutes(1);

	private final ChallengeStore challenges;
	private final AppUserRepository users;
	private final DeviceCredentialRepository devices;
	private final RefreshTokenRepository refreshTokens;
	private final UserRecoveryRepository recoveries;
	private final TokenService tokens;
	private final EmailCipher emailCipher;
	private final RecoveryMailer mailer;
	private final Hashing hashing;
	private final TaxistesProperties props;

	AuthService(ChallengeStore challenges, AppUserRepository users, DeviceCredentialRepository devices,
			RefreshTokenRepository refreshTokens, UserRecoveryRepository recoveries, TokenService tokens,
			EmailCipher emailCipher, RecoveryMailer mailer, Hashing hashing, TaxistesProperties props) {
		this.challenges = challenges;
		this.users = users;
		this.devices = devices;
		this.refreshTokens = refreshTokens;
		this.recoveries = recoveries;
		this.tokens = tokens;
		this.emailCipher = emailCipher;
		this.mailer = mailer;
		this.hashing = hashing;
		this.props = props;
	}

	@Transactional
	public ChallengeResponse challenge() {
		ChallengeStore.Challenge c = challenges.issue();
		return new ChallengeResponse(c.value(), c.expiresAt());
	}

	/** New pseudonymous account bound to the presented key; returns the one-time recovery code. */
	// noRollbackFor: a consumed challenge must stay consumed even when the request then fails
	@Transactional(noRollbackFor = ApiException.class)
	public AuthSession register(RegisterRequest req, Locale requestLocale) {
		DeviceKeys.PublicKey key = provePossession(req.key());
		requireUnregistered(key);
		String locale = req.locale() != null ? req.locale() : SupportedLocales.contentLocale(requestLocale);
		AppUser user = users.save(new AppUser(users.allocatePseudonym(), locale));
		String recoveryCode = Secrets.recoveryCode();
		recoveries.save(new UserRecovery(user.getId(), recoveryCodeHash(recoveryCode)));
		DeviceCredential device = devices.save(new DeviceCredential(user.getId(), key.jwkJson(), key.thumbprint(),
				req.platform()));
		return session(user, device, recoveryCode, requestLocale);
	}

	@Transactional(noRollbackFor = ApiException.class)
	public TokenResponse login(LoginRequest req) {
		// the challenge is burnt before anything else so a failed attempt cannot be replayed
		boolean fresh = challenges.consume(req.challenge());
		DeviceCredential device = devices.findById(req.deviceId())
				.filter(d -> !d.isRevoked())
				.orElseThrow(AuthService::failed);
		AppUser user = users.findById(device.getUserId())
				.filter(u -> u.getStatus() == AppUser.Status.ACTIVE)
				.orElseThrow(AuthService::failed);
		if (!fresh) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "auth.challenge.invalid");
		}
		if (!DeviceKeys.verify(DeviceKeys.parse(device.getPublicKeyJwk()).key(), req.challenge(), req.signature())) {
			throw failed();
		}
		Instant today = today();
		device.touch(today);
		user.touch(today);
		return TokenResponse.of(tokens.issue(user.getId(), device.getId()));
	}

	public TokenResponse refresh(String refreshToken) {
		return TokenResponse.of(tokens.rotate(refreshToken));
	}

	public void logout(String refreshToken) {
		tokens.revoke(refreshToken);
	}

	/**
	 * Moves an account to a new device with the recovery code or an e-mailed code. Every other
	 * device is signed out: if the code was stolen, the real owner notices immediately.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public AuthSession recover(RecoverRequest req, Locale requestLocale) {
		boolean byCode = req.recoveryCode() != null && !req.recoveryCode().isBlank();
		boolean byEmail = req.email() != null && req.emailCode() != null;
		if (byCode == byEmail) {
			throw ApiException.badRequest("recovery.method");
		}
		DeviceKeys.PublicKey key = provePossession(req.key());
		requireUnregistered(key);

		UserRecovery recovery;
		String newRecoveryCode = null;
		Instant now = Instant.now();
		if (byCode) {
			recovery = recoveries.findByRecoveryCodeHash(recoveryCodeHash(req.recoveryCode()))
					.orElseThrow(AuthService::recoveryInvalid);
			// a recovery code is single use: hand out the next one with the new session
			newRecoveryCode = Secrets.recoveryCode();
			recovery.setRecoveryCodeHash(recoveryCodeHash(newRecoveryCode));
		}
		else {
			recovery = findByEmail(req.email()).orElseThrow(AuthService::recoveryInvalid);
			String codeHash = emailCodeHash(RecoveryMailer.Purpose.RECOVER, recovery.getUserId(),
					EmailCipher.normalize(req.email()), req.emailCode().strip());
			if (!recovery.consumeEmailCode(codeHash, now, EMAIL_CODE_MAX_ATTEMPTS)) {
				throw recoveryInvalid();
			}
		}
		AppUser user = users.findById(recovery.getUserId())
				.filter(u -> u.getStatus() == AppUser.Status.ACTIVE)
				.orElseThrow(AuthService::recoveryInvalid);

		devices.revokeAllForUser(user.getId(), now);
		refreshTokens.revokeAllForUser(user.getId(), now);
		DeviceCredential device = devices.save(new DeviceCredential(user.getId(), key.jwkJson(), key.thumbprint(),
				req.platform()));
		user.touch(today());
		return session(user, device, newRecoveryCode, requestLocale);
	}

	/**
	 * Sends a recovery code if the address belongs to an account. The answer never says whether
	 * it does, so the endpoint cannot be used to test addresses.
	 */
	@Transactional
	public void startEmailRecovery(String email, Locale locale) {
		requireMailer();
		String normalized = EmailCipher.normalize(email);
		findByEmail(normalized).ifPresent(recovery -> {
			if (recentlySent(recovery)) {
				return;
			}
			String code = Secrets.emailCode();
			recovery.startEmailCode(emailCodeHash(RecoveryMailer.Purpose.RECOVER, recovery.getUserId(), normalized, code),
					Instant.now().plus(props.auth().emailCodeTtl()));
			mailer.send(normalized, code, RecoveryMailer.Purpose.RECOVER, locale);
		});
	}

	// --- shared with AccountService ----------------------------------------------------

	String recoveryCodeHash(String code) {
		return hashing.stable("recovery:" + Secrets.normalizeRecoveryCode(code));
	}

	String emailCodeHash(RecoveryMailer.Purpose purpose, UUID userId, String normalizedEmail, String code) {
		return hashing.stable("email-code:" + purpose + ":" + userId + ":" + normalizedEmail + ":" + code);
	}

	boolean recentlySent(UserRecovery recovery) {
		Instant expires = recovery.getEmailCodeExpiresAt();
		return expires != null
				&& Instant.now().isBefore(expires.minus(props.auth().emailCodeTtl()).plus(EMAIL_RESEND_INTERVAL));
	}

	void requireMailer() {
		if (!mailer.available()) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "recovery.email.unavailable");
		}
	}

	static Instant today() {
		return Instant.now().truncatedTo(ChronoUnit.DAYS); // day precision is all we need to know
	}

	// -------------------------------------------------------------------------------------

	private Optional<UserRecovery> findByEmail(String email) {
		return recoveries.findByEmailHash(emailCipher.hash(EmailCipher.normalize(email)));
	}

	private DeviceKeys.PublicKey provePossession(KeyProof proof) {
		if (!challenges.consume(proof.challenge())) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "auth.challenge.invalid");
		}
		DeviceKeys.PublicKey key = DeviceKeys.parse(proof.publicKeyJwk());
		if (!DeviceKeys.verify(key.key(), proof.challenge(), proof.signature())) {
			throw failed();
		}
		return key;
	}

	private void requireUnregistered(DeviceKeys.PublicKey key) {
		if (devices.findByKeyThumbprint(key.thumbprint()).isPresent()) {
			throw new ApiException(HttpStatus.CONFLICT, "auth.key.registered");
		}
	}

	private AuthSession session(AppUser user, DeviceCredential device, String recoveryCode, Locale locale) {
		TokenService.Tokens t = tokens.issue(user.getId(), device.getId());
		return new AuthSession(user.getId(), device.getId(),
				Pseudonyms.render(user.getPseudonym(), SupportedLocales.contentLocale(locale)), recoveryCode, "Bearer",
				t.accessToken(), t.accessTokenExpiresAt(), t.refreshToken(), t.refreshTokenExpiresAt());
	}

	private static ApiException failed() {
		return new ApiException(HttpStatus.UNAUTHORIZED, "auth.failed");
	}

	private static ApiException recoveryInvalid() {
		return ApiException.badRequest("recovery.invalid");
	}
}
