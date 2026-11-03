-- Phase 14: evidence (photos, videos, PDF documents) attached to reports.
-- (The driver profiles of plan §9.13 move to V14.)
--
-- Files are kept exactly as sent, metadata included (date, GPS position, device: part of the evidence), and are
-- encrypted by the backend before they reach the store (local disk in development, an S3-compatible host in
-- production). Each file has its own key, wrapped with TAXISTES_EVIDENCE_KEY and kept here: deleting the row makes
-- the stored bytes unreadable even if deleting them from the store failed.

-- ---------------------------------------------------------------------------
-- Verified profiles: partner accounts (transport authority, lawyer, police…) created by an administrator.
-- They sign in like staff (password + TOTP) and may only view evidence.
-- ---------------------------------------------------------------------------
ALTER TABLE staff_account DROP CONSTRAINT chk_staff_role;
ALTER TABLE staff_account ADD CONSTRAINT chk_staff_role CHECK (role IN ('VERIFIED', 'MODERATOR', 'ADMIN'));
ALTER TABLE staff_account ADD COLUMN organisation varchar(120);

-- ---------------------------------------------------------------------------
-- Upload right: handed to the app that sent the report (attested apps only), for a limited time.
-- ---------------------------------------------------------------------------
CREATE TABLE evidence_upload (
    report_id    uuid PRIMARY KEY REFERENCES report(id) ON DELETE CASCADE,
    token_hash   varchar(128) NOT NULL,           -- SHA-256 of the token returned with the new report
    expires_at   timestamptz  NOT NULL
);

-- ---------------------------------------------------------------------------
-- The files. report_id becomes NULL when the report is deleted; the cleanup job then deletes the stored file.
-- ---------------------------------------------------------------------------
CREATE TABLE evidence (
    id            uuid PRIMARY KEY,
    report_id     uuid REFERENCES report(id) ON DELETE SET NULL,
    kind          varchar(10)  NOT NULL,           -- PHOTO | VIDEO | DOCUMENT
    media_type    varchar(40)  NOT NULL,           -- as detected from the bytes, never as declared
    size_bytes    bigint       NOT NULL,           -- as sent, before encryption
    sha256        varchar(64)  NOT NULL,           -- of the bytes as sent: shows the file was not altered since
    metadata_enc  bytea,                           -- EXIF/QuickTime/PDF metadata as JSON, AES-GCM with the file key
    duration_ms   integer,                         -- videos only
    storage_key   varchar(80)  NOT NULL UNIQUE,
    wrapped_key   bytea        NOT NULL,           -- AES-GCM(evidence key, file key), bound to the id
    status        varchar(10)  NOT NULL DEFAULT 'PENDING',
    reviewed_by   uuid REFERENCES staff_account(id) ON DELETE SET NULL,
    reviewed_at   timestamptz,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT chk_evidence_kind CHECK (kind IN ('PHOTO', 'VIDEO', 'DOCUMENT')),
    CONSTRAINT chk_evidence_status CHECK (status IN ('PENDING', 'ACCEPTED'))
);
CREATE INDEX idx_evidence_report ON evidence(report_id);
CREATE INDEX idx_evidence_pending ON evidence(created_at) WHERE status = 'PENDING';
CREATE INDEX idx_evidence_orphan ON evidence(id) WHERE report_id IS NULL;

-- ---------------------------------------------------------------------------
-- Who opened which file. No foreign key to evidence: the trail outlives the file.
-- ---------------------------------------------------------------------------
CREATE TABLE evidence_access (
    id           bigserial PRIMARY KEY,
    evidence_id  uuid        NOT NULL,
    report_id    uuid,
    staff_id     uuid        NOT NULL REFERENCES staff_account(id) ON DELETE CASCADE,
    accessed_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_evidence_access_at ON evidence_access(accessed_at DESC);
