package tn.taxistes.moderation;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.account.Secrets;
import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.moderation.ModerationDtos.StaffDto;
import tn.taxistes.moderation.ModerationDtos.StaffSession;
import tn.taxistes.moderation.ModerationDtos.StaffSetupLink;
import tn.taxistes.moderation.ModerationDtos.TotpEnrolment;

/**
 * Staff sign-in: password (bcrypt) plus a TOTP code, each code usable once. Every failure answers the
 * same 401, whether the address is unknown, the password or the code wrong, or the account locked.
 * Accounts are created by an administrator (or the bootstrap) as a single-use setup link.
 */
@Service
class StaffAuthService {

	static final String AUDIENCE = "taxistes-staff";
	static final String ROLE_CLAIM = "role";
	static final String VERSION_CLAIM = "sv";
	private static final String ISSUER = "taxistes";
	private static final String TOTP_ISSUER = "Taxistes";

	private final StaffAccountRepository staff;
	private final TotpSecretCipher cipher;
	private final JwtEncoder encoder;
	private final TaxistesProperties.Staff config;
	private final PasswordEncoder passwords = new BCryptPasswordEncoder(12);
	/** Compared against when the address is unknown, so timing does not reveal which addresses exist. */
	private final String dummyHash = passwords.encode(Secrets.token());

	StaffAuthService(StaffAccountRepository staff, TotpSecretCipher cipher, JwtEncoder encoder,
			TaxistesProperties props) {
		this.staff = staff;
		this.cipher = cipher;
		this.encoder = encoder;
		this.config = props.staff();
	}

	static String normalizeEmail(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	@Transactional(noRollbackFor = ApiException.class)
	public StaffSession login(String email, String password, String code) {
		Instant now = Instant.now();
		StaffAccount account = staff.findByEmail(normalizeEmail(email)).orElse(null);
		if (account == null || account.getPasswordHash() == null) {
			passwords.matches(password, dummyHash);
			throw invalidLogin();
		}
		if (!passwords.matches(password, account.getPasswordHash()) | account.isLocked(now)
				| account.isDisabled() | !account.isSetUp()) {
			if (!account.isLocked(now)) {
				account.loginFailed(now, config.maxFailedLogins(), config.lockout());
			}
			throw invalidLogin();
		}
		OptionalLong step = Totp.match(cipher.decrypt(account.getTotpSecretEnc(), account.getId()), code, now);
		if (step.isEmpty() || (account.getTotpLastStep() != null && step.getAsLong() <= account.getTotpLastStep())) {
			account.loginFailed(now, config.maxFailedLogins(), config.lockout());
			throw invalidLogin();
		}
		account.loggedIn(now, step.getAsLong());
		return session(account, now);
	}

	@Transactional
	public void logout(UUID staffId) {
		staff.findById(staffId).ifPresent(StaffAccount::revokeTokens);
	}

	/** First step of a setup link: creates the TOTP secret, or shows the same one again. */
	@Transactional
	public TotpEnrolment startSetup(String token) {
		StaffAccount account = bySetupToken(token);
		byte[] secret;
		if (account.getTotpSecretEnc() == null) {
			secret = Totp.newSecret();
			account.enrolTotp(cipher.encrypt(secret, account.getId()));
		}
		else {
			secret = cipher.decrypt(account.getTotpSecretEnc(), account.getId());
		}
		return new TotpEnrolment(account.getEmail(), Totp.base32(secret),
				Totp.uri(TOTP_ISSUER, account.getEmail(), secret));
	}

	/** Second step: the first code proves the authenticator works; the password is set and the link dies. */
	@Transactional
	public StaffSession completeSetup(String token, String password, String code) {
		Instant now = Instant.now();
		StaffAccount account = bySetupToken(token);
		if (account.getTotpSecretEnc() == null) {
			throw ApiException.badRequest("staff.setup.invalid");
		}
		OptionalLong step = Totp.match(cipher.decrypt(account.getTotpSecretEnc(), account.getId()), code, now);
		if (step.isEmpty()) {
			throw ApiException.badRequest("staff.totp.invalid");
		}
		account.completeSetup(passwords.encode(password), step.getAsLong());
		account.loggedIn(now, step.getAsLong());
		return session(account, now);
	}

	// --- administration ------------------------------------------------------------------

	@Transactional(readOnly = true)
	public List<StaffDto> list() {
		return staff.findAllByOrderByCreatedAtAsc().stream().map(StaffDto::of).toList();
	}

	@Transactional(readOnly = true)
	public StaffDto get(UUID id) {
		return StaffDto.of(find(id));
	}

	@Transactional
	public StaffSetupLink create(String email, StaffRole role) {
		return create(email, role, null);
	}

	/** A verified profile must say who it works for: the access log shows it next to each file opened. */
	@Transactional
	public StaffSetupLink create(String email, StaffRole role, String organisation) {
		String normalized = normalizeEmail(email);
		String org = organisation == null || organisation.isBlank() ? null : organisation.strip();
		if (role == StaffRole.VERIFIED && org == null) {
			throw ApiException.badRequest("staff.organisation.required");
		}
		if (staff.findByEmail(normalized).isPresent()) {
			throw ApiException.conflict("staff.email.taken");
		}
		return newSetupLink(staff.save(new StaffAccount(normalized, role, org)));
	}

	/** Forgotten password or lost phone: both factors are wiped and a new link issued. */
	@Transactional
	public StaffSetupLink reset(UUID id) {
		StaffAccount account = find(id);
		if (account.isDisabled()) {
			throw ApiException.badRequest("staff.disabled");
		}
		return newSetupLink(account);
	}

	@Transactional
	public StaffDto setDisabled(UUID id, boolean disabled, UUID actingStaffId) {
		if (id.equals(actingStaffId)) {
			throw ApiException.badRequest("staff.self");
		}
		StaffAccount account = find(id);
		if (disabled && !account.isDisabled()) {
			account.disable(Instant.now());
		}
		else if (!disabled) {
			account.enable();
		}
		return StaffDto.of(account);
	}

	/** First administrator of a fresh install; returns null when staff accounts already exist. */
	@Transactional
	public StaffSetupLink bootstrap(String email) {
		if (staff.count() > 0) {
			return null;
		}
		return newSetupLink(staff.save(new StaffAccount(normalizeEmail(email), StaffRole.ADMIN)));
	}

	private StaffSetupLink newSetupLink(StaffAccount account) {
		String token = Secrets.token();
		Instant expires = Instant.now().plus(config.setupTtl());
		account.startSetup(Secrets.sha256(token), expires);
		return new StaffSetupLink(StaffDto.of(account), token, expires);
	}

	private StaffAccount bySetupToken(String token) {
		return staff.findBySetupTokenHash(Secrets.sha256(token))
				.filter(a -> a.hasUsableSetup(Instant.now()))
				.orElseThrow(() -> ApiException.badRequest("staff.setup.invalid"));
	}

	private StaffAccount find(UUID id) {
		return staff.findById(id).orElseThrow(() -> ApiException.notFound("staff.notFound"));
	}

	private StaffSession session(StaffAccount account, Instant now) {
		Instant expires = now.plus(config.tokenTtl());
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(ISSUER)
				.audience(List.of(AUDIENCE))
				.subject(account.getId().toString())
				.claim(ROLE_CLAIM, account.getRole().name())
				.claim(VERSION_CLAIM, account.getTokenVersion())
				.issuedAt(now)
				.expiresAt(expires)
				.build();
		String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.ES256).build(), claims))
				.getTokenValue();
		return new StaffSession(token, expires, StaffDto.of(account));
	}

	private static ApiException invalidLogin() {
		return new ApiException(HttpStatus.UNAUTHORIZED, "staff.login.invalid");
	}
}
