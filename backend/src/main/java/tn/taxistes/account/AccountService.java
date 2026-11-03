package tn.taxistes.account;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.account.AccountDtos.DeviceDto;
import tn.taxistes.account.AccountDtos.DeviceList;
import tn.taxistes.account.AccountDtos.IdentityDocumentRequest;
import tn.taxistes.account.AccountDtos.MeResponse;
import tn.taxistes.account.AccountDtos.RecoveryCodeResponse;
import tn.taxistes.account.AccountDtos.RecoveryStatus;
import tn.taxistes.account.AccountDtos.UpdateMeRequest;
import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.report.ReportService;

/** The signed-in user's own account: profile, devices, recovery options and erasure. */
@Service
public class AccountService {

	private final AppUserRepository users;
	private final DeviceCredentialRepository devices;
	private final RefreshTokenRepository refreshTokens;
	private final UserRecoveryRepository recoveries;
	private final AuthService auth;
	private final EmailCipher emailCipher;
	private final RecoveryMailer mailer;
	private final ReportService reports;
	private final IdentityDocuments identityDocuments;
	private final TaxistesProperties props;

	AccountService(AppUserRepository users, DeviceCredentialRepository devices, RefreshTokenRepository refreshTokens,
			UserRecoveryRepository recoveries, AuthService auth, EmailCipher emailCipher, RecoveryMailer mailer,
			ReportService reports, IdentityDocuments identityDocuments, TaxistesProperties props) {
		this.users = users;
		this.devices = devices;
		this.refreshTokens = refreshTokens;
		this.recoveries = recoveries;
		this.auth = auth;
		this.emailCipher = emailCipher;
		this.mailer = mailer;
		this.reports = reports;
		this.identityDocuments = identityDocuments;
		this.props = props;
	}

	@Transactional(readOnly = true)
	public MeResponse me(UUID userId, Locale locale) {
		AppUser user = user(userId);
		UserRecovery recovery = recoveries.findById(userId).orElse(null);
		String maskedEmail = recovery != null && recovery.hasEmail()
				? EmailCipher.mask(emailCipher.decrypt(recovery.getEmailEnc(), userId))
				: null;
		return new MeResponse(user.getId(), user.displayPseudonym(SupportedLocales.contentLocale(locale)),
				user.getCustomPseudonym() != null, user.getLocale(), user.getCreatedAt(),
				new RecoveryStatus(recovery != null, maskedEmail, mailer.available()),
				identityDocuments.find(userId).orElse(null));
	}

	/** Declares (or replaces) the identity document that makes this account's reports more credible. */
	@Transactional
	public MeResponse declareIdentityDocument(UUID userId, IdentityDocumentRequest req, Locale locale) {
		user(userId);
		identityDocuments.declare(userId, req.type(), req.number());
		return me(userId, locale);
	}

	@Transactional
	public void removeIdentityDocument(UUID userId) {
		identityDocuments.remove(userId);
	}

	@Transactional
	public MeResponse update(UUID userId, UpdateMeRequest req, Locale locale) {
		AppUser user = user(userId);
		if (req.locale() != null) {
			user.setLocale(req.locale());
		}
		if (Boolean.TRUE.equals(req.regeneratePseudonym())) {
			user.setPseudonym(users.allocatePseudonym());
			user.setCustomPseudonym(null);
		}
		else if (req.pseudonym() != null) {
			user.setCustomPseudonym(req.pseudonym().isBlank() ? null : customPseudonym(userId, req.pseudonym()));
		}
		return me(userId, locale);
	}

	/** 400 when the name is not acceptable, 409 when another account already chose it. */
	private String customPseudonym(UUID userId, String raw) {
		String name = Pseudonyms.normalizeCustom(raw);
		if (users.customPseudonymTakenByOther(name, userId)) {
			throw ApiException.conflict("pseudonym.taken");
		}
		return name;
	}

	@Transactional(readOnly = true)
	public DeviceList devices(UUID userId, UUID currentDeviceId) {
		return new DeviceList(devices.findByUserIdAndRevokedAtIsNullOrderByCreatedAt(userId).stream()
				.map(d -> new DeviceDto(d.getId(), d.getPlatform(), d.getCreatedAt(), d.getLastUsedAt(),
						d.getId().equals(currentDeviceId)))
				.toList());
	}

	/** Signs a device out for good (lost or sold phone). Its access token stops working at once. */
	@Transactional
	public void revokeDevice(UUID userId, UUID deviceId) {
		DeviceCredential device = devices.findById(deviceId)
				.filter(d -> d.getUserId().equals(userId) && !d.isRevoked())
				.orElseThrow(() -> ApiException.notFound("device.notFound"));
		Instant now = Instant.now();
		device.revoke(now);
		refreshTokens.revokeAllForDevice(deviceId, now);
	}

	/** Replaces the recovery code; the previous one stops working. */
	@Transactional
	public RecoveryCodeResponse newRecoveryCode(UUID userId) {
		String code = Secrets.recoveryCode();
		UserRecovery recovery = recoveries.findById(userId)
				.orElseGet(() -> recoveries.save(new UserRecovery(userId, null)));
		recovery.setRecoveryCodeHash(auth.recoveryCodeHash(code));
		return new RecoveryCodeResponse(code);
	}

	/** Step 1 of attaching an e-mail: a code goes to the address, nothing is stored yet. */
	@Transactional
	public void startEmailVerification(UUID userId, String email, Locale locale) {
		auth.requireMailer();
		user(userId);
		String normalized = EmailCipher.normalize(email);
		UserRecovery recovery = recoveries.findById(userId)
				.orElseGet(() -> recoveries.save(new UserRecovery(userId, null)));
		if (auth.recentlySent(recovery)) {
			return;
		}
		String code = Secrets.emailCode();
		recovery.startEmailCode(auth.emailCodeHash(RecoveryMailer.Purpose.VERIFY, userId, normalized, code),
				Instant.now().plus(props.auth().emailCodeTtl()));
		mailer.send(normalized, code, RecoveryMailer.Purpose.VERIFY, locale);
	}

	/** Step 2: the code proves the user reads that inbox; only now is the address stored (encrypted). */
	@Transactional(noRollbackFor = ApiException.class)
	public MeResponse confirmEmail(UUID userId, String email, String code, Locale locale) {
		String normalized = EmailCipher.normalize(email);
		UserRecovery recovery = recoveries.findById(userId).orElseThrow(() -> ApiException.badRequest("recovery.invalid"));
		String codeHash = auth.emailCodeHash(RecoveryMailer.Purpose.VERIFY, userId, normalized, code.strip());
		if (!recovery.consumeEmailCode(codeHash, Instant.now(), AuthService.EMAIL_CODE_MAX_ATTEMPTS)) {
			throw ApiException.badRequest("recovery.invalid");
		}
		String hash = emailCipher.hash(normalized);
		recoveries.findByEmailHash(hash)
				.filter(other -> !other.getUserId().equals(userId))
				.ifPresent(other -> {
					throw new ApiException(HttpStatus.CONFLICT, "recovery.email.taken");
				});
		recovery.setEmail(hash, emailCipher.encrypt(normalized, userId));
		return me(userId, locale);
	}

	@Transactional
	public void removeEmail(UUID userId) {
		recoveries.findById(userId).ifPresent(UserRecovery::clearEmail);
	}

	/**
	 * Right to erasure. Deleting the user row cascades to devices, tokens, recovery data and flags;
	 * reports are de-linked by the database ({@code ON DELETE SET NULL}), or withdrawn first on request. Their install
	 * hash is dropped first, or the reports of the erased account would stay linked to one another.
	 */
	@Transactional
	public void delete(UUID userId, boolean withdrawReports) {
		AppUser user = user(userId);
		if (withdrawReports) {
			reports.withdrawAll(userId);
		}
		reports.forgetInstallHashes(userId);
		users.delete(user);
	}

	private AppUser user(UUID userId) {
		return users.findById(userId).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "auth.failed"));
	}
}
