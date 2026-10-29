package tn.taxistes.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * How an account comes back after the device is lost. Kept in its own table so the optional
 * e-mail can be erased on its own. Nothing here is reversible without server secrets.
 */
@Entity
@Table(name = "user_recovery")
public class UserRecovery {

	@Id
	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "recovery_code_hash", length = 128)
	private String recoveryCodeHash;

	@Column(name = "email_hash", length = 128)
	private String emailHash;

	@Column(name = "email_enc")
	private byte[] emailEnc;

	@Column(name = "email_code_hash", length = 128)
	private String emailCodeHash;

	@Column(name = "email_code_expires_at")
	private Instant emailCodeExpiresAt;

	@Column(name = "email_code_attempts")
	private short emailCodeAttempts;

	@Column(name = "created_at")
	private Instant createdAt;

	protected UserRecovery() {
	}

	UserRecovery(UUID userId, String recoveryCodeHash) {
		this.userId = userId;
		this.recoveryCodeHash = recoveryCodeHash;
		this.createdAt = Instant.now();
	}

	public UUID getUserId() {
		return userId;
	}

	void setRecoveryCodeHash(String recoveryCodeHash) {
		this.recoveryCodeHash = recoveryCodeHash;
	}

	byte[] getEmailEnc() {
		return emailEnc;
	}

	boolean hasEmail() {
		return emailHash != null;
	}

	void setEmail(String emailHash, byte[] emailEnc) {
		this.emailHash = emailHash;
		this.emailEnc = emailEnc;
		clearEmailCode();
	}

	void clearEmail() {
		setEmail(null, null);
	}

	Instant getEmailCodeExpiresAt() {
		return emailCodeExpiresAt;
	}

	void startEmailCode(String codeHash, Instant expiresAt) {
		this.emailCodeHash = codeHash;
		this.emailCodeExpiresAt = expiresAt;
		this.emailCodeAttempts = 0;
	}

	/** Checks a submitted code; each call burns an attempt, and the code is single use. */
	boolean consumeEmailCode(String codeHash, Instant now, int maxAttempts) {
		if (emailCodeHash == null || emailCodeExpiresAt == null || !now.isBefore(emailCodeExpiresAt)
				|| emailCodeAttempts >= maxAttempts) {
			return false;
		}
		emailCodeAttempts++;
		if (!emailCodeHash.equals(codeHash)) {
			return false;
		}
		clearEmailCode();
		return true;
	}

	private void clearEmailCode() {
		this.emailCodeHash = null;
		this.emailCodeExpiresAt = null;
		this.emailCodeAttempts = 0;
	}
}
