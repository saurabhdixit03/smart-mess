-- ==========================================
-- AppSumo Unmatched License Keys
-- ==========================================
--
-- Durable handling for an event that names a license key which is
-- not yet linked to a licence.
--
-- Why this table exists
-- --------------------
--
-- AppSumo can deliver a DEACTIVATE for a key that never reached this
-- system, for example when the purchase event that would have linked
-- it failed to arrive. A validly signed event must still be
-- acknowledged, because rejecting it makes AppSumo retry the same
-- delivery repeatedly.
--
-- But acknowledging it must not discard what it says. Two things
-- have to survive:
--
--   * That this key was seen at all, so the event can be reconciled
--     when the key is later linked.
--   * The event ordering watermark, so that an older ACTIVATE
--     arriving after a DEACTIVATE cannot reactivate the key. This is
--     the important one. A key that was deactivated on AppSumo must
--     not become active here just because the activation event was
--     delivered late.
--
-- The existing appsumo_license_keys table cannot hold this. Its
-- mess_license_id column is not nullable and references a licence,
-- which does not exist for an unmatched key. Relaxing that column
-- would change a constraint of an already applied migration and
-- would allow a key record with no licence, which the rest of the
-- processing logic does not expect.
--
-- A separate table therefore records an unmatched key, and the
-- watermark is transferred to the real key record on reconciliation.
--
-- ==========================================

CREATE TABLE appsumo_unmatched_license_keys (
    appsumo_unmatched_license_key_id BIGINT NOT NULL AUTO_INCREMENT,

    -- The keyed HMAC-SHA256 digest of the license key.
    --
    -- The complete key is never stored here. This is the same keyed
    -- hash that appsumo_license_keys uses, so a key is found the
    -- same way whether it is matched or not.
    key_lookup_hash VARCHAR(64) NOT NULL,

    -- The event that first recorded this unmatched key.
    first_seen_event_type VARCHAR(20) NOT NULL,

    -- The AppSumo license_status as received. Diagnostics only.
    first_seen_license_status VARCHAR(20) NULL,

    first_seen_tier_code VARCHAR(50) NULL,

    -- The event ordering watermark.
    --
    -- Scoped to this individual license key, exactly as the
    -- watermark on appsumo_license_keys is. A null watermark means
    -- no event has been applied for this key yet.
    last_event_created_at BIGINT NULL,
    last_event_rank INT NULL,
    last_event_type VARCHAR(20) NULL,

    -- Set when the key is subsequently linked to a licence, so a
    -- reconciliation cannot be applied twice.
    reconciled_at DATETIME(6) NULL,

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (appsumo_unmatched_license_key_id),

    -- A license key appears at most once in this table.
    --
    -- This is the idempotency key for a concurrent delivery of an
    -- unmatched event, and it works for a key that has no licence,
    -- which the licence-scoped constraint cannot do.
    CONSTRAINT uk_appsumo_unmatched_keys_lookup_hash
        UNIQUE (key_lookup_hash),

    INDEX idx_appsumo_unmatched_keys_reconciled
        (reconciled_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- ==========================================
-- Link the event ledger to an unmatched key
-- ==========================================
--
-- An event that named an unmatched key can now be linked to the
-- record that holds its watermark. The column stays nullable because
-- most events reference a linked key record instead.
--
ALTER TABLE appsumo_license_events
    ADD COLUMN unmatched_license_key_record_id BIGINT NULL
        AFTER license_key_record_id;

ALTER TABLE appsumo_license_events
    ADD CONSTRAINT fk_appsumo_license_events_unmatched_key
        FOREIGN KEY (unmatched_license_key_record_id)
        REFERENCES appsumo_unmatched_license_keys (
            appsumo_unmatched_license_key_id
        )
        ON DELETE SET NULL;

CREATE INDEX idx_appsumo_license_events_unmatched_key
    ON appsumo_license_events (unmatched_license_key_record_id);
