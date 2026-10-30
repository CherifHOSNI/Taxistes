-- Phase 6: staff accounts, moderation, user flags and device attestation.
-- (The driver profiles of plan §9.13 move to V7.)

-- ---------------------------------------------------------------------------
-- Staff: password + TOTP, created through a single-use setup link
-- ---------------------------------------------------------------------------
ALTER TABLE staff_account
    DROP COLUMN totp_secret,
    ADD COLUMN totp_secret_enc     bytea,                  -- AES-GCM, bound to the staff id
    ADD COLUMN totp_last_step      bigint,                 -- a code is accepted once
    ADD COLUMN setup_token_hash    varchar(128) UNIQUE,    -- SHA-256 of the setup link token
    ADD COLUMN setup_expires_at    timestamptz,
    ADD COLUMN failed_logins       smallint    NOT NULL DEFAULT 0,
    ADD COLUMN locked_until        timestamptz,
    ADD COLUMN token_version       integer     NOT NULL DEFAULT 0,       -- bumped by logout, reset and disable: older tokens stop working
    ADD COLUMN last_login_at       timestamptz;
ALTER TABLE staff_account ALTER COLUMN password_hash DROP NOT NULL;  -- NULL until the setup is completed
ALTER TABLE staff_account ADD CONSTRAINT chk_staff_role CHECK (role IN ('MODERATOR', 'ADMIN'));

-- ---------------------------------------------------------------------------
-- Moderation log: staff_id NULL = automatic action (e.g. hidden after several flags)
-- ---------------------------------------------------------------------------
ALTER TABLE moderation_action
    ALTER COLUMN staff_id DROP NOT NULL,
    ALTER COLUMN action TYPE varchar(24),
    ADD COLUMN from_status varchar(16),
    ADD COLUMN to_status   varchar(16);
CREATE INDEX idx_moderation_action_created ON moderation_action(created_at DESC);

-- ---------------------------------------------------------------------------
-- Flags raised by signed-in users; resolved by the next moderator decision on the report
-- ---------------------------------------------------------------------------
ALTER TABLE report_flag
    ADD COLUMN comment      varchar(500),
    ADD COLUMN status       varchar(16) NOT NULL DEFAULT 'OPEN',   -- OPEN | UPHELD | DISMISSED
    ADD COLUMN resolved_at  timestamptz,
    ADD CONSTRAINT chk_report_flag_status CHECK (status IN ('OPEN', 'UPHELD', 'DISMISSED'));
CREATE INDEX idx_report_flag_open ON report_flag(report_id) WHERE status = 'OPEN';

-- ---------------------------------------------------------------------------
-- Attestation: only the verdict is kept on the report, never the token
-- ---------------------------------------------------------------------------
ALTER TABLE report ADD COLUMN attestation_result varchar(24);   -- PLAY_VERIFIED | APP_ATTEST_VERIFIED | CAPTCHA_ONLY | NONE

-- Apple App Attest keys: attested once, then every assertion must raise the counter.
-- The key id is per app install and is never stored on reports.
CREATE TABLE app_attest_key (
    key_id        varchar(64) PRIMARY KEY,     -- base64 SHA-256 of the public key
    public_key    bytea       NOT NULL,        -- X.509 SubjectPublicKeyInfo
    sign_count    bigint      NOT NULL,
    environment   varchar(16) NOT NULL,        -- development | production
    created_at    timestamptz NOT NULL DEFAULT now(),
    last_used_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_app_attest_key_last_used ON app_attest_key(last_used_at);
