package tn.taxistes.moderation;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A verified profile, moderator or administrator. Entirely separate from citizen accounts ({@code app_user}). */
@Entity
@Table(name = "staff_account")
class StaffAccount {

	@Id
	private UUID id;

	@Column(length = 254)
	private String email;

	@Column(name = "password_hash", length = 128)
	private String passwordHash;

	@Column(name = "totp_secret_enc")
	private byte[] totpSecretEnc;

	@Column(name = "totp_last_step")
	private Long totpLastStep;

	@Enumerated(EnumType.STRING)
	@Column(length = 16)
	private StaffRole role;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "disabled_at")
	private Instant disabledAt;

	@Column(name = "setup_token_hash", length = 128)
	private String setupTokenHash;

	@Column(name = "setup_expires_at")
	private Instant setupExpiresAt;

	@Column(name = "failed_logins")
	private int failedLogins;

	@Column(name = "locked_until")
	private Instant lockedUntil;

	@Column(name = "token_version")
	private int tokenVersion;

	@Column(name = "last_login_at")
	private Instant lastLoginAt;

	/** Who a VERIFIED profile works for, shown in the access log. */
	@Column(length = 120)
	private String organisation;

	protected StaffAccount() {
	}

	StaffAccount(String email, StaffRole role) {
		this(email, role, null);
	}

	StaffAccount(String email, StaffRole role, String organisation) {
		this.id = UUID.randomUUID();
		this.email = email;
		this.role = role;
		this.organisation = organisation;
		this.createdAt = Instant.now();
	}

	UUID getId() {
		return id;
	}

	String getEmail() {
		return email;
	}

	StaffRole getRole() {
		return role;
	}

	String getPasswordHash() {
		return passwordHash;
	}

	byte[] getTotpSecretEnc() {
		return totpSecretEnc;
	}

	Long getTotpLastStep() {
		return totpLastStep;
	}

	int getTokenVersion() {
		return tokenVersion;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	Instant getDisabledAt() {
		return disabledAt;
	}

	String getOrganisation() {
		return organisation;
	}

	Instant getLastLoginAt() {
		return lastLoginAt;
	}

	boolean isDisabled() {
		return disabledAt != null;
	}

	boolean isSetUp() {
		return passwordHash != null && totpSecretEnc != null && setupTokenHash == null;
	}

	boolean isLocked(Instant now) {
		return lockedUntil != null && lockedUntil.isAfter(now);
	}

	boolean hasUsableSetup(Instant now) {
		return setupTokenHash != null && setupExpiresAt != null && setupExpiresAt.isAfter(now) && !isDisabled();
	}

	/** Wipes both factors and every session; the person sets them again from a new link. */
	void startSetup(String tokenHash, Instant expiresAt) {
		this.passwordHash = null;
		this.totpSecretEnc = null;
		this.totpLastStep = null;
		this.setupTokenHash = tokenHash;
		this.setupExpiresAt = expiresAt;
		this.failedLogins = 0;
		this.lockedUntil = null;
		this.tokenVersion++;
	}

	void enrolTotp(byte[] secretEnc) {
		this.totpSecretEnc = secretEnc;
	}

	void completeSetup(String passwordHash, long totpStep) {
		this.passwordHash = passwordHash;
		this.totpLastStep = totpStep;
		this.setupTokenHash = null;
		this.setupExpiresAt = null;
	}

	/** Counts a failed login; after {@code max} in a row the account is locked for {@code lockout}. */
	void loginFailed(Instant now, int max, Duration lockout) {
		failedLogins++;
		if (failedLogins >= max) {
			lockedUntil = now.plus(lockout);
			failedLogins = 0;
		}
	}

	void loggedIn(Instant now, long totpStep) {
		failedLogins = 0;
		lockedUntil = null;
		lastLoginAt = now;
		totpLastStep = totpStep;
	}

	void revokeTokens() {
		tokenVersion++;
	}

	void disable(Instant now) {
		disabledAt = now;
		tokenVersion++;
	}

	void enable() {
		disabledAt = null;
	}
}
