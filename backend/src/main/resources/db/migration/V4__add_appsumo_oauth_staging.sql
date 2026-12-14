-- ==========================================
-- AppSumo OAuth Staging and Flow Outcome
-- ==========================================
--
-- Extends the pending OAuth flow with the fields needed to stage a
-- licence between the AppSumo callback and the owner's explicit
-- confirmation, and with an explicit record of how the flow ended.
--
-- Why the outcome column exists
-- ----------------------------
--
-- consumed_at alone cannot distinguish a flow that was successfully
-- confirmed from one that merely expired and was cleaned up. A
-- confirmation that reads a non-null consumed_at as "already
-- confirmed" would report a licence as linked when it was never
-- linked.
--
-- flow_status records the outcome explicitly:
--
--   PENDING    created, nothing staged
--   STAGED     the licence is staged and awaiting confirmation
--   CONFIRMED  the licence was linked successfully
--   EXPIRED    the flow expired and was cleaned up
--   SUPERSEDED a newer flow for the same owner replaced this one
--
-- Only CONFIRMED means the licence was linked.
--
-- Why this migration exists
-- -----------------------
--
-- The AppSumo callback is reached by a browser redirect and carries
-- no Authorization header. The callback exchanges the authorization
-- code, retrieves the licence and STAGES it. Linking happens in a
-- second, fully authenticated step.
--
-- Between those two steps the licence key has to survive. It cannot
-- be re-derived, because the authorization code is single use. It
-- also must not be stored in plaintext.
--
-- appsumo_oauth_states already holds the pending flow, so the staged
-- licence is stored on the same row. One entity, one lifecycle:
--
--   created -> staged -> confirmed
--              |
--              +-> expired or superseded
--
-- No new table is created and no existing table is modified.
-- V1, V2 and V3 are not modified by this migration.
-- ==========================================

ALTER TABLE appsumo_oauth_states
    ADD COLUMN flow_status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        AFTER state_hash,
    ADD COLUMN license_key_ciphertext VARBINARY(512) NULL
        AFTER license_key_lookup_hash,
    ADD COLUMN staged_license_status VARCHAR(20) NULL
        AFTER license_key_ciphertext,
    ADD COLUMN staged_license_tier INT NULL
        AFTER staged_license_status,
    ADD COLUMN staged_at DATETIME(6) NULL
        AFTER staged_license_tier;

-- ==========================================
-- Indexes
-- ==========================================
--
-- Both indexes are NON-UNIQUE.
--
-- No UNIQUE constraint is placed on license_key_lookup_hash. The
-- column holds a value only while a flow is STAGED and is cleared
-- when the flow reaches CONFIRMED, EXPIRED or SUPERSEDED, so its
-- occupancy is bounded by the number of in-flight flows rather than
-- by the number of licences ever linked.
--
-- A unique index here would turn a stale row into a permanent
-- lockout for that licence, which is exactly the failure mode this
-- design must avoid.
--
-- Uniqueness of a linked licence is enforced instead by
-- uk_appsumo_license_keys_lookup_hash on appsumo_license_keys, which
-- is the authoritative table and never loses a row.
--
CREATE INDEX idx_appsumo_oauth_states_status
    ON appsumo_oauth_states (flow_status, expires_at);

CREATE INDEX idx_appsumo_oauth_states_staged_key
    ON appsumo_oauth_states (license_key_lookup_hash);
