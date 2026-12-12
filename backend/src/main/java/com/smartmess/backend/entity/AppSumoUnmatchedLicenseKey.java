package com.smartmess.backend.entity;

import java.time.LocalDateTime;

import com.smartmess.backend.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A license key that AppSumo has named but that is not yet linked to
 * a licence.
 *
 * <p>AppSumo can deliver an event for a key that never reached this
 * system. Such an event is acknowledged rather than rejected, because
 * rejecting it makes AppSumo retry the same delivery repeatedly. The
 * key is recorded here so that what the event said is not lost.
 *
 * <p>Only the keyed HMAC-SHA256 digest of the license key is stored.
 * The complete key is never held in this table.
 *
 * <p>The event ordering watermark is what makes the record useful.
 * A key that was deactivated on AppSumo must not become active here
 * because an older activation event arrived late, so the watermark
 * of the unmatched key is compared against every later event for the
 * same key. When the key is subsequently linked to a licence, the
 * watermark is transferred to the real key record.
 */
@Entity
@Table(
        name = "appsumo_unmatched_license_keys",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_appsumo_unmatched_keys_lookup_hash",
                        columnNames = "key_lookup_hash"
                )
        },
        indexes = {
                @Index(
                        name = "idx_appsumo_unmatched_keys_reconciled",
                        columnList = "reconciled_at"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
public class AppSumoUnmatchedLicenseKey extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "appsumo_unmatched_license_key_id")
    private Long appSumoUnmatchedLicenseKeyId;

    /*
     * The keyed HMAC-SHA256 digest of the license key.
     *
     * The complete key is never stored here. This is the same keyed
     * hash that AppSumoLicenseKey uses, so a key is found the same
     * way whether it is matched or not.
     */
    @Column(name = "key_lookup_hash", nullable = false, length = 64)
    private String keyLookupHash;

    /*
     * The event that first recorded this unmatched key.
     */
    @Column(name = "first_seen_event_type", nullable = false, length = 20)
    private String firstSeenEventType;

    /*
     * The AppSumo license_status as received. Diagnostics only.
     */
    @Column(name = "first_seen_license_status", length = 20)
    private String firstSeenLicenseStatus;

    @Column(name = "first_seen_tier_code", length = 50)
    private String firstSeenTierCode;

    /*
     * The event ordering watermark, scoped to this individual
     * license key.
     *
     * A null value means no event has been applied for this key yet,
     * so every event must be evaluated.
     */
    @Column(name = "last_event_created_at")
    private Long lastEventCreatedAt;

    @Column(name = "last_event_rank")
    private Integer lastEventRank;

    @Column(name = "last_event_type", length = 20)
    private String lastEventType;

    /*
     * Set when the key is subsequently linked to a licence, so that
     * a reconciliation cannot be applied twice.
     */
    @Column(name = "reconciled_at")
    private LocalDateTime reconciledAt;
}
