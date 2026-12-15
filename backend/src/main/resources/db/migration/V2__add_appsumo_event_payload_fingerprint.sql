-- ==========================================
-- AppSumo Event Payload Fingerprint
-- ==========================================
--
-- Adds a deterministic fingerprint of the exact raw webhook body to
-- the event ledger, and enforces its uniqueness.
--
-- Why this is needed
-- ------------------
--
-- V1 made the event ledger idempotent with a unique constraint over
-- (license_key_record_id, event_type, event_created_at).
--
-- That constraint is not sufficient. license_key_record_id is
-- nullable, because a purchase event can arrive for a license key
-- that is not yet linked to a licence. MySQL allows any number of
-- NULL values in a unique index, so every such unlinked event was
-- admitted, and a duplicate delivery of an unlinked event was
-- applied a second time.
--
-- The fingerprint fixes this. It is the SHA-256 digest of the exact
-- raw request body, which is what AppSumo signs and what it
-- retransmits byte for byte on a retry. A unique constraint over
-- the fingerprint therefore rejects a duplicate delivery whether or
-- not the event is linked to a key record.
--
-- The fingerprint is a digest, not the payload. No license key
-- material is stored by this migration, and the raw body is not
-- persisted anywhere.
--
-- ==========================================

ALTER TABLE appsumo_license_events
    ADD COLUMN payload_fingerprint VARCHAR(64) NULL AFTER event_priority;

-- ==========================================
-- Backfill
-- ==========================================
--
-- The V1 ledger is empty in every environment, so no backfill is
-- required. The column stays nullable so that an event row written
-- before this migration, or by a partially rolled back deployment,
-- does not block the unique index below.
--
-- A NULL fingerprint does not participate in the uniqueness check.
-- New rows always carry a fingerprint.
--
-- ==========================================

-- ==========================================
-- Uniqueness
-- ==========================================
--
-- The unique index over the fingerprint is the idempotency
-- mechanism for every delivery, including deliveries for a key that
-- is not yet linked.
--
-- The index is created after the column so that a database which
-- already holds duplicate rows is not blocked from applying the
-- migration. The ledger is empty, so the index is created cleanly.
--
ALTER TABLE appsumo_license_events
    ADD CONSTRAINT uk_appsumo_license_events_fingerprint
        UNIQUE (payload_fingerprint);
