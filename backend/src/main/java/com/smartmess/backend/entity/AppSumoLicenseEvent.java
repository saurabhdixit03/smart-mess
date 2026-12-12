package com.smartmess.backend.entity;

import java.time.LocalDateTime;

import com.smartmess.backend.common.BaseEntity;
import com.smartmess.backend.enums.LicenseEventProcessingStatus;
import com.smartmess.backend.enums.LicenseEventType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * An append-only record of one AppSumo webhook delivery.
 *
 * <p>Every verified delivery is recorded, including duplicates and
 * events that were superseded by ordering, so the ledger remains a
 * complete audit trail.
 *
 * <p>No license key material is stored on this entity. The event
 * references the {@link AppSumoLicenseKey} row instead, and the key
 * itself must be resolved through that row when required. Raw webhook
 * payloads, signature headers and secrets are never stored.
 *
 * <p>The unique constraint over
 * {@code (licenseKeyRecordId, eventType, eventCreatedAt)} is the
 * idempotency mechanism: a duplicate delivery fails on insert rather
 * than being applied a second time.
 */
@Entity
@Table(
        name = "appsumo_license_events",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_appsumo_license_events_idempotency",
                        columnNames = {
                                "license_key_record_id",
                                "event_type",
                                "event_created_at"
                        }
                ),
                @UniqueConstraint(
                        name = "uk_appsumo_license_events_fingerprint",
                        columnNames = "payload_fingerprint"
                )
        },
        indexes = {
                @Index(
                        name = "idx_appsumo_license_events_key_created",
                        columnList = "license_key_record_id, event_created_at"
                ),
                @Index(
                        name = "idx_appsumo_license_events_status",
                        columnList = "processing_status, created_at"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
public class AppSumoLicenseEvent extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "appsumo_license_event_id")
    private Long appSumoLicenseEventId;

    /*
     * The key record the event applies to.
     *
     * Nullable because a purchase event can arrive for a key that is
     * not yet linked to a licence row.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "license_key_record_id")
    private AppSumoLicenseKey licenseKeyRecord;

    /*
     * The unmatched key record the event applies to.
     *
     * Nullable because most events reference a linked key record
     * instead. An event that named a key which is not yet linked to a
     * licence is linked here, so the event and its watermark are not
     * lost.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "unmatched_license_key_record_id")
    private AppSumoUnmatchedLicenseKey unmatchedLicenseKeyRecord;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 20)
    private LicenseEventType eventType;

    /*
     * The documented ordering priority of the event type, used to
     * break ties on equal eventCreatedAt values.
     */
    @Column(name = "event_priority", nullable = false)
    private Integer eventPriority;

    /*
     * The SHA-256 fingerprint of the exact raw webhook body.
     *
     * AppSumo retransmits a webhook byte for byte when it retries, so
     * the fingerprint of a retry is identical to the fingerprint of
     * the original delivery. The unique constraint over this column
     * is the idempotency mechanism.
     *
     * The fingerprint works for an event that is not yet linked to a
     * key record, which the key scoped constraint cannot do, because
     * MySQL permits any number of NULL values in a unique index.
     *
     * This is a digest, never the payload. The raw body is never
     * persisted.
     */
    @Column(name = "payload_fingerprint", length = 64)
    private String payloadFingerprint;

    /*
     * AppSumo created_at, in milliseconds since the Unix epoch.
     *
     * This is the ordering key and is stable across retries.
     */
    @Column(name = "event_created_at", nullable = false)
    private Long eventCreatedAt;

    /*
     * AppSumo event_timestamp, in milliseconds.
     *
     * Diagnostics only. It changes on every retry and must never be
     * used for ordering.
     */
    @Column(name = "event_timestamp")
    private Long eventTimestamp;

    /*
     * The AppSumo license_status as received.
     *
     * Diagnostics only. A deactivate event can carry 'ACTIVE', so the
     * event type, not this value, decides revocation.
     */
    @Column(name = "received_license_status", length = 20)
    private String receivedLicenseStatus;

    @Column(name = "received_tier_code", length = 50)
    private String receivedTierCode;

    /*
     * True for AppSumo test webhooks.
     */
    @Column(name = "is_test_event", nullable = false)
    private boolean testEvent = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 20)
    private LicenseEventProcessingStatus processingStatus =
            LicenseEventProcessingStatus.PENDING;

    /*
     * Safe diagnostic summary.
     *
     * Must never contain a license key, a signature, a secret or a
     * raw payload.
     */
    @Column(length = 500)
    private String detail;

    /*
     * Safe diagnostic summary of a failure.
     *
     * Same restrictions as the detail column.
     */
    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;
}
