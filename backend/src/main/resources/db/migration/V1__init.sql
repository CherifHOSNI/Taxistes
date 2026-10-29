-- Taxistes schema v1.
-- Conventions: uuid primary keys, timestamptz timestamps, geometry in WGS84 (SRID 4326).
-- Privacy: no personal data is stored in clear. IPs are never stored; install ids and
-- recovery emails are stored only as peppered hashes / ciphertext (see docs/privacy-design.md).

CREATE EXTENSION IF NOT EXISTS postgis;

-- ---------------------------------------------------------------------------
-- Identity (anonymous device-based accounts)
-- ---------------------------------------------------------------------------
CREATE TABLE app_user (
    id            uuid PRIMARY KEY,
    pseudonym     varchar(64)  NOT NULL UNIQUE,
    locale        varchar(8)   NOT NULL DEFAULT 'en',
    status        varchar(16)  NOT NULL DEFAULT 'ACTIVE',   -- ACTIVE | SUSPENDED | DELETED
    created_at    timestamptz  NOT NULL DEFAULT now(),
    last_seen_at  timestamptz
);

CREATE TABLE device_credential (
    id              uuid PRIMARY KEY,
    user_id         uuid        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    public_key_jwk  text        NOT NULL,
    platform        varchar(8)  NOT NULL,                     -- IOS | ANDROID | WEB
    created_at      timestamptz NOT NULL DEFAULT now(),
    last_used_at    timestamptz,
    revoked_at      timestamptz
);
CREATE INDEX idx_device_credential_user ON device_credential(user_id);

CREATE TABLE refresh_token (
    id           uuid PRIMARY KEY,
    user_id      uuid        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_hash   varchar(128) NOT NULL UNIQUE,
    expires_at   timestamptz NOT NULL,
    revoked_at   timestamptz,
    replaced_by  uuid
);
CREATE INDEX idx_refresh_token_user ON refresh_token(user_id);

CREATE TABLE user_recovery (
    user_id             uuid PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    email_hash          varchar(128) UNIQUE,   -- HMAC(pepper, normalised email), lookup only
    email_enc           bytea,                 -- AES-GCM ciphertext, separate key
    recovery_code_hash  varchar(128),          -- alternative with zero PII
    created_at          timestamptz NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------------
-- Taxonomy (translations live in DB so new types ship without an app release)
-- ---------------------------------------------------------------------------
CREATE TABLE incident_type (
    code        varchar(40) PRIMARY KEY,
    severity    smallint    NOT NULL CHECK (severity BETWEEN 1 AND 5),
    sort_order  integer     NOT NULL DEFAULT 0,
    active      boolean     NOT NULL DEFAULT true
);

CREATE TABLE incident_type_i18n (
    type_code    varchar(40)  NOT NULL REFERENCES incident_type(code) ON DELETE CASCADE,
    locale       varchar(8)   NOT NULL,                      -- en | fr | ar-TN
    label        varchar(120) NOT NULL,
    description  varchar(500),
    PRIMARY KEY (type_code, locale)
);

-- ---------------------------------------------------------------------------
-- Geography: governorates / delegations used to place reports without an external geocoder
-- ---------------------------------------------------------------------------
CREATE TABLE admin_area (
    id         uuid PRIMARY KEY,
    code       varchar(16) NOT NULL UNIQUE,                  -- ISO 3166-2 for governorates (TN-11 …)
    level      varchar(16) NOT NULL,                         -- GOVERNORATE | DELEGATION
    parent_id  uuid REFERENCES admin_area(id),
    name_en    varchar(120) NOT NULL,
    name_fr    varchar(120) NOT NULL,
    name_ar    varchar(120) NOT NULL,
    geom       geometry(MultiPolygon, 4326)
);
CREATE INDEX idx_admin_area_geom ON admin_area USING GIST (geom);
CREATE INDEX idx_admin_area_level ON admin_area(level);

-- ---------------------------------------------------------------------------
-- Taxis: a vehicle identity aggregated from reports (plate and/or number). Never a person.
-- ---------------------------------------------------------------------------
CREATE TABLE taxi (
    id                uuid PRIMARY KEY,
    plate_normalized  varchar(16) UNIQUE,
    taxi_number       varchar(16),
    governorate_id    uuid REFERENCES admin_area(id),
    first_seen_at     timestamptz NOT NULL DEFAULT now(),
    report_count      integer     NOT NULL DEFAULT 0,
    CONSTRAINT chk_taxi_identity CHECK (plate_normalized IS NOT NULL OR taxi_number IS NOT NULL)
);
-- taxi numbers repeat across governorates, so they are only unique within one
CREATE UNIQUE INDEX uq_taxi_number_governorate
    ON taxi(taxi_number, governorate_id) WHERE plate_normalized IS NULL;

-- ---------------------------------------------------------------------------
-- Reports
-- ---------------------------------------------------------------------------
CREATE TABLE report (
    id                  uuid PRIMARY KEY,
    reporter_user_id    uuid REFERENCES app_user(id) ON DELETE SET NULL,   -- NULL = anonymous
    anon_install_hash   varchar(128),                                       -- HMAC(pepper, install id); rate-limit/dedup only
    taxi_id             uuid REFERENCES taxi(id),
    raw_taxi_number     varchar(32),
    raw_plate           varchar(32),
    incident_type_code  varchar(40) NOT NULL REFERENCES incident_type(code),
    other_description   varchar(1000),
    details             jsonb,
    occurred_at         timestamptz NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    location            geometry(Point, 4326),
    location_precision  varchar(16) NOT NULL,              -- EXACT | APPROX_100M | AREA_ONLY
    governorate_id      uuid REFERENCES admin_area(id),
    delegation_id       uuid REFERENCES admin_area(id),
    status              varchar(16) NOT NULL,              -- PENDING | PUBLISHED | HIDDEN | REMOVED
    language            varchar(8)  NOT NULL,
    client_platform     varchar(8)                         -- IOS | ANDROID | WEB
);
CREATE INDEX idx_report_location       ON report USING GIST (location);
CREATE INDEX idx_report_taxi           ON report(taxi_id);
CREATE INDEX idx_report_status_created ON report(status, created_at DESC);
CREATE INDEX idx_report_type           ON report(incident_type_code);
CREATE INDEX idx_report_reporter       ON report(reporter_user_id) WHERE reporter_user_id IS NOT NULL;
CREATE INDEX idx_report_install        ON report(anon_install_hash) WHERE anon_install_hash IS NOT NULL;

-- ---------------------------------------------------------------------------
-- Moderation
-- ---------------------------------------------------------------------------
CREATE TABLE staff_account (
    id             uuid PRIMARY KEY,
    email          varchar(254) NOT NULL UNIQUE,
    password_hash  varchar(128) NOT NULL,
    totp_secret    varchar(128),
    role           varchar(16)  NOT NULL,                 -- MODERATOR | ADMIN
    created_at     timestamptz  NOT NULL DEFAULT now(),
    disabled_at    timestamptz
);

CREATE TABLE report_flag (
    id               uuid PRIMARY KEY,
    report_id        uuid NOT NULL REFERENCES report(id) ON DELETE CASCADE,
    flagger_user_id  uuid NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    reason           varchar(40) NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (report_id, flagger_user_id)
);

CREATE TABLE moderation_action (
    id          uuid PRIMARY KEY,
    report_id   uuid NOT NULL REFERENCES report(id) ON DELETE CASCADE,
    staff_id    uuid NOT NULL REFERENCES staff_account(id),
    action      varchar(16) NOT NULL,                     -- PUBLISH | HIDE | REMOVE | RESTORE
    note        varchar(500),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_moderation_action_report ON moderation_action(report_id);
