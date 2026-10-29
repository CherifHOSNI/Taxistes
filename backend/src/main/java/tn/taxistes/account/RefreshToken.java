package tn.taxistes.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A rotating refresh token. Only its SHA-256 is stored; the token itself is shown once. */
@Entity
@Table(name = "refresh_token")
public class RefreshToken {

	@Id
	private UUID id;

	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "device_id")
	private UUID deviceId;

	@Column(name = "token_hash", length = 128)
	private String tokenHash;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "expires_at")
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "replaced_by")
	private UUID replacedBy;

	protected RefreshToken() {
	}

	RefreshToken(UUID userId, UUID deviceId, String tokenHash, Instant expiresAt) {
		this.id = UUID.randomUUID();
		this.userId = userId;
		this.deviceId = deviceId;
		this.tokenHash = tokenHash;
		this.createdAt = Instant.now();
		this.expiresAt = expiresAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public UUID getDeviceId() {
		return deviceId;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	boolean isUsable(Instant now) {
		return revokedAt == null && now.isBefore(expiresAt);
	}

	/** True when this token was already rotated: presenting it again means it leaked. */
	boolean wasRotated() {
		return replacedBy != null;
	}

	void rotateTo(UUID successor, Instant now) {
		this.revokedAt = now;
		this.replacedBy = successor;
	}

	void revoke(Instant now) {
		if (revokedAt == null) {
			this.revokedAt = now;
		}
	}
}
