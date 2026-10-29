package tn.taxistes.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import tn.taxistes.report.ClientPlatform;

/** The public half of a key that never leaves the device (Secure Enclave / Keystore / WebCrypto). */
@Entity
@Table(name = "device_credential")
public class DeviceCredential {

	@Id
	private UUID id;

	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "public_key_jwk")
	private String publicKeyJwk;

	@Column(name = "key_thumbprint", length = 64)
	private String keyThumbprint;

	@Enumerated(EnumType.STRING)
	@Column(length = 8)
	private ClientPlatform platform;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "last_used_at")
	private Instant lastUsedAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	protected DeviceCredential() {
	}

	DeviceCredential(UUID userId, String publicKeyJwk, String keyThumbprint, ClientPlatform platform) {
		this.id = UUID.randomUUID();
		this.userId = userId;
		this.publicKeyJwk = publicKeyJwk;
		this.keyThumbprint = keyThumbprint;
		this.platform = platform;
		this.createdAt = Instant.now();
		this.lastUsedAt = AuthService.today();
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getPublicKeyJwk() {
		return publicKeyJwk;
	}

	public ClientPlatform getPlatform() {
		return platform;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getLastUsedAt() {
		return lastUsedAt;
	}

	public boolean isRevoked() {
		return revokedAt != null;
	}

	void revoke(Instant now) {
		this.revokedAt = now;
	}

	void touch(Instant now) {
		this.lastUsedAt = now;
	}
}
