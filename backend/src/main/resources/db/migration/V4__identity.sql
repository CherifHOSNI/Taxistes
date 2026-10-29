-- Phase 2: anonymous device identity.
-- An account is a set of device public keys plus a server pseudonym. Nothing here identifies a
-- person: the optional recovery email is a peppered hash (lookup) + AES-GCM ciphertext.

-- One account per device key: the RFC 7638 thumbprint makes re-registration of the same key a no-op.
ALTER TABLE device_credential ADD COLUMN key_thumbprint varchar(64) NOT NULL;
CREATE UNIQUE INDEX uq_device_credential_thumbprint ON device_credential(key_thumbprint);

-- Refresh tokens rotate per device; revoking a device revokes its tokens.
ALTER TABLE refresh_token
    ADD COLUMN device_id  uuid        NOT NULL REFERENCES device_credential(id) ON DELETE CASCADE,
    ADD COLUMN created_at timestamptz NOT NULL DEFAULT now();
CREATE INDEX idx_refresh_token_device ON refresh_token(device_id);
CREATE INDEX idx_refresh_token_expires ON refresh_token(expires_at);

-- Recovery codes are looked up by hash; e-mail recovery uses a short-lived one-time code.
CREATE UNIQUE INDEX uq_user_recovery_code ON user_recovery(recovery_code_hash) WHERE recovery_code_hash IS NOT NULL;
ALTER TABLE user_recovery
    ADD COLUMN email_code_hash       varchar(128),
    ADD COLUMN email_code_expires_at timestamptz,
    ADD COLUMN email_code_attempts   smallint NOT NULL DEFAULT 0;

-- Login nonces: single use, deleted on consumption, expired rows purged hourly.
CREATE TABLE auth_challenge (
    nonce       varchar(64) PRIMARY KEY,
    expires_at  timestamptz NOT NULL
);
CREATE INDEX idx_auth_challenge_expires ON auth_challenge(expires_at);
