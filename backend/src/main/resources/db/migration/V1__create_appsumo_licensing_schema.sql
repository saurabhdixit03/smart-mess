-- ==========================================
-- AppSumo Licensing Schema
-- ==========================================
--
-- Creates the foundational tables for AppSumo SaaS licensing.
--
-- Scope of this migration:
--   mess_licenses         - the commercial licensing relationship for one Mess.
--   appsumo_license_keys  - current and historical AppSumo license keys.
--   appsumo_license_events- append-only webhook event ledger.
--   appsumo_oauth_states  - short-lived OAuth state values for account linking.
--
-- Security notes:
--   * No column in this schema stores a plaintext AppSumo license key.
--     appsumo_license_keys stores an AES-256-GCM ciphertext and a
--     separate keyed HMAC-SHA256 lookup hash.
--   * appsumo_license_events deliberately stores no license key and no
--     raw webhook payload, so a leaked event row cannot expose a key.
--   * appsumo_oauth_states stores a SHA-256 hash of the state value,
--     never the state value itself.
--
-- This migration only creates new tables. It does not alter, rename or
-- drop any existing application table.
-- ==========================================

-- ==========================================
-- mess_licenses
-- ==========================================
-- The commercial licensing relationship for a Mess.
--
-- Exactly one row per Mess (uk_mess_licenses_mess). The provider
-- identifies the licensing source; AppSumo is the only provider in
-- this milestone.
--
-- The license key itself is deliberately NOT stored here. It lives in
-- appsumo_license_keys so that key rotation on upgrade or downgrade
-- never overwrites history.
--
-- license_status is a commercial status and is intentionally separate
-- from mess_owners.status. A deactivated commercial license never
-- changes the owner account status.
--
CREATE TABLE mess_licenses (
    license_id BIGINT NOT NULL AUTO_INCREMENT,
    mess_id BIGINT NOT NULL,

    provider ENUM('APPSUMO') NOT NULL DEFAULT 'APPSUMO',
    license_status ENUM('INACTIVE', 'ACTIVE', 'DEACTIVATED')
        NOT NULL DEFAULT 'INACTIVE',
    tier_code VARCHAR(50) NULL,

    activated_at DATETIME(6) NULL,
    deactivated_at DATETIME(6) NULL,

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (license_id),

    CONSTRAINT uk_mess_licenses_mess
        UNIQUE (mess_id),

    CONSTRAINT uk_mess_licenses_mess_provider
        UNIQUE (mess_id, provider),

    CONSTRAINT fk_mess_licenses_mess
        FOREIGN KEY (mess_id)
        REFERENCES messes (mess_id)
        ON DELETE CASCADE,

    INDEX idx_mess_licenses_provider_status (provider, license_status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- ==========================================
-- appsumo_license_keys
-- ==========================================
-- Current and historical AppSumo license keys for a Mess.
--
-- One row per distinct AppSumo license key. An upgrade or downgrade
-- issues a NEW key and therefore a NEW row. The superseded key is
-- retained and linked through prev_license_key_id.
--
-- key_ciphertext holds the AES-256-GCM ciphertext of the complete
-- license key. key_lookup_hash holds a keyed HMAC-SHA256 of the same
-- key and is the only column used for deterministic lookup. The two
-- use different secrets so a lookup hash cannot be used to derive
-- the encryption key.
--
-- The event ordering watermark is scoped to this individual license
-- key, matching the documented AppSumo ordering rule that events are
-- ordered per license key by created_at, with event priority breaking
-- ties. last_event_created_at and last_event_rank are nullable: a null
-- watermark means no event has been applied for this key yet and every
-- event must be evaluated.
--
CREATE TABLE appsumo_license_keys (
    appsumo_license_key_id BIGINT NOT NULL AUTO_INCREMENT,
    mess_license_id BIGINT NOT NULL,

    key_ciphertext VARBINARY(512) NOT NULL,
    key_lookup_hash VARCHAR(64) NOT NULL,

    -- The key this key replaced, set on the NEW key during an
    -- upgrade or downgrade. Null for the first key of a licence.
    prev_license_key_id BIGINT NULL,

    key_status ENUM('INACTIVE', 'ACTIVE', 'DEACTIVATED')
        NOT NULL DEFAULT 'INACTIVE',
    tier_code VARCHAR(50) NULL,

    -- Per key event ordering watermark.
    last_event_created_at BIGINT NULL,
    last_event_rank INT NULL,
    last_event_type VARCHAR(20) NULL,

    activated_at DATETIME(6) NULL,
    deactivated_at DATETIME(6) NULL,

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (appsumo_license_key_id),

    -- A license key is unique within its licensing relationship.
    CONSTRAINT uk_appsumo_license_keys_lookup_hash
        UNIQUE (key_lookup_hash),

    CONSTRAINT fk_appsumo_license_keys_mess_license
        FOREIGN KEY (mess_license_id)
        REFERENCES mess_licenses (license_id)
        ON DELETE CASCADE,

    CONSTRAINT fk_appsumo_license_keys_prev_key
        FOREIGN KEY (prev_license_key_id)
        REFERENCES appsumo_license_keys (appsumo_license_key_id)
        ON DELETE SET NULL,

    INDEX idx_appsumo_license_keys_mess_license
        (mess_license_id),

    INDEX idx_appsumo_license_keys_prev_key
        (prev_license_key_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- ==========================================
-- appsumo_license_events
-- ==========================================
-- Append-only ledger of AppSumo webhook events.
--
-- A row is recorded for every verified event, including duplicates and
-- events that were superseded by ordering. The ledger is the
-- idempotency record: the unique key on
-- (license_key_record_id, event_type, event_created_at) makes a
-- duplicate delivery fail on insert rather than being applied twice.
--
-- No license key material is stored here. license_key_record_id points
-- at the appsumo_license_keys row instead, and the key itself must be
-- resolved through that row when required.
--
-- event_priority stores the documented AppSumo ordering rank for the
-- event type, used to break ties on event_created_at.
--
CREATE TABLE appsumo_license_events (
    appsumo_license_event_id BIGINT NOT NULL AUTO_INCREMENT,

    -- The key record the event applies to. Nullable because a
    -- purchase event may arrive for a key that is not yet linked to
    -- a licence row.
    license_key_record_id BIGINT NULL,

    event_type ENUM(
        'PURCHASE',
        'ACTIVATE',
        'UPGRADE',
        'DOWNGRADE',
        'DEACTIVATE',
        'MIGRATE'
    ) NOT NULL,
    event_priority INT NOT NULL,

    -- AppSumo created_at, in milliseconds since the Unix epoch.
    -- This is the ordering key and is stable across retries.
    event_created_at BIGINT NOT NULL,

    -- AppSumo event_timestamp, in milliseconds. Diagnostics only.
    -- It changes on every retry and must never be used for ordering.
    event_timestamp BIGINT NULL,

    -- AppSumo license_status as received. Diagnostics only. A
    -- deactivate event can carry 'ACTIVE', so the event type, not
    -- this value, decides revocation.
    received_license_status VARCHAR(20) NULL,

    received_tier_code VARCHAR(50) NULL,

    -- True for AppSumo test webhooks.
    --
    -- BIT(1) is used because every boolean column in this schema is
    -- a bit column. The MySQL BOOLEAN alias resolves to tinyint(1),
    -- which would make this table the only one with a different
    -- boolean storage type.
    is_test_event BIT(1) NOT NULL DEFAULT b'0',

    -- Processing outcome of this delivery.
    processing_status ENUM(
        'PENDING',
        'APPLIED',
        'DUPLICATE',
        'SUPERSEDED',
        'IGNORED',
        'FAILED'
    ) NOT NULL DEFAULT 'PENDING',

    -- Safe diagnostic summary. Must never contain a license key,
    -- a signature, a secret or a raw payload.
    detail VARCHAR(500) NULL,

    -- Safe diagnostic summary of a failure. Same restrictions.
    error_message VARCHAR(500) NULL,

    processed_at DATETIME(6) NULL,

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (appsumo_license_event_id),

    CONSTRAINT uk_appsumo_license_events_idempotency
        UNIQUE (license_key_record_id, event_type, event_created_at),

    CONSTRAINT fk_appsumo_license_events_key
        FOREIGN KEY (license_key_record_id)
        REFERENCES appsumo_license_keys (appsumo_license_key_id)
        ON DELETE CASCADE,

    INDEX idx_appsumo_license_events_key_created
        (license_key_record_id, event_created_at),

    INDEX idx_appsumo_license_events_status
        (processing_status, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- ==========================================
-- appsumo_oauth_states
-- ==========================================
-- Short-lived OAuth state values used to protect the AppSumo OAuth
-- callback against CSRF and to associate a pending account linking
-- attempt with a Mess or owner.
--
-- Only a SHA-256 hash of the state value is stored, never the value
-- itself, so a leaked row cannot be replayed as a valid callback.
--
-- The state is single use: consumed_at is set on first successful
-- redemption. expires_at bounds the validity window.
--
CREATE TABLE appsumo_oauth_states (
    appsumo_oauth_state_id BIGINT NOT NULL AUTO_INCREMENT,

    -- SHA-256 hex digest of the state value.
    state_hash VARCHAR(64) NOT NULL,

    mess_id BIGINT NULL,
    mess_owner_id BIGINT NULL,

    -- The licence key this state is being linked to, stored only as
    -- the keyed HMAC lookup hash.
    license_key_lookup_hash VARCHAR(64) NULL,

    redirect_uri VARCHAR(500) NULL,

    expires_at DATETIME(6) NOT NULL,
    consumed_at DATETIME(6) NULL,

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (appsumo_oauth_state_id),

    CONSTRAINT uk_appsumo_oauth_states_state_hash
        UNIQUE (state_hash),

    CONSTRAINT fk_appsumo_oauth_states_mess
        FOREIGN KEY (mess_id)
        REFERENCES messes (mess_id)
        ON DELETE CASCADE,

    CONSTRAINT fk_appsumo_oauth_states_mess_owner
        FOREIGN KEY (mess_owner_id)
        REFERENCES mess_owners (mess_owner_id)
        ON DELETE CASCADE,

    INDEX idx_appsumo_oauth_states_expires
        (expires_at),

    INDEX idx_appsumo_oauth_states_mess
        (mess_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
