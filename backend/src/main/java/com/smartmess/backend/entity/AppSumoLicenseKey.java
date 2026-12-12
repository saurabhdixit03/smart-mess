package com.smartmess.backend.entity;

import java.time.LocalDateTime;

import com.smartmess.backend.common.BaseEntity;
import com.smartmess.backend.enums.LicenseKeyStatus;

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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A single AppSumo license key belonging to a {@link MessLicense}.
 *
 * <p>A licence accumulates one row per distinct AppSumo license key.
 * Every upgrade or downgrade issues a new key, so it produces a new
 * row and links back to the key it replaced through
 * {@code prevLicenseKey}. The superseded key is retained as history
 * and is never overwritten.
 *
 * <p>The complete license key is never stored in plaintext. It is held
 * as an AES-256-GCM ciphertext in {@code keyCiphertext}. The only
 * column used for deterministic lookup is {@code keyLookupHash}, a
 * keyed HMAC-SHA256 digest of the same key.
 *
 * <p>The event ordering watermark is scoped to this individual key,
 * matching the documented AppSumo rule that events are ordered per
 * license key. A null watermark means no event has been applied for
 * this key yet, so every event must be evaluated.
 */
@Entity
@Table(
        name = "appsumo_license_keys",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_appsumo_license_keys_lookup_hash",
                        columnNames = "key_lookup_hash"
                )
        },
        indexes = {
                @Index(
                        name = "idx_appsumo_license_keys_mess_license",
                        columnList = "mess_license_id"
                ),
                @Index(
                        name = "idx_appsumo_license_keys_prev_key",
                        columnList = "prev_license_key_id"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
public class AppSumoLicenseKey extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "appsumo_license_key_id")
    private Long appSumoLicenseKeyId;

    /*
     * The licence this key belongs to.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mess_license_id", nullable = false)
    private MessLicense messLicense;

    /*
     * The AES-256-GCM ciphertext of the complete license key.
     *
     * The length matches the migration, so the local schema created
     * by Hibernate is identical to the production schema created by
     * Flyway.
     *
     * Never log this value and never return it through an API.
     */
    @Column(
            name = "key_ciphertext",
            nullable = false,
            columnDefinition = "VARBINARY(512)"
    )
    private byte[] keyCiphertext;

    /*
     * The keyed HMAC-SHA256 digest of the license key.
     *
     * This is the only value used for a deterministic lookup. It uses
     * a different secret from the encryption, so it cannot be used to
     * derive the encryption key.
     */
    @Column(name = "key_lookup_hash", nullable = false, length = 64)
    private String keyLookupHash;

    /*
     * The key this key replaced, set on the NEW key during an upgrade
     * or downgrade. Null for the first key of a licence.
     *
     * The relationship is many to one rather than one to one. A key
     * can be the predecessor of more than one replacement over its
     * lifetime, for example when a customer downgrades and later
     * upgrades back to the original tier, which issues a new key
     * again. The migration declares a plain foreign key, and this
     * mapping matches it.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "prev_license_key_id")
    private AppSumoLicenseKey prevLicenseKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "key_status", nullable = false, length = 20)
    private LicenseKeyStatus keyStatus = LicenseKeyStatus.INACTIVE;

    @Column(name = "tier_code", length = 50)
    private String tierCode;

    /*
     * Per key event ordering watermark.
     *
     * lastEventCreatedAt holds the AppSumo created_at of the last
     * applied event for this key, in milliseconds. lastEventRank holds
     * the priority of that event and breaks ties on equal
     * lastEventCreatedAt. Both are null until an event is applied.
     */
    @Column(name = "last_event_created_at")
    private Long lastEventCreatedAt;

    @Column(name = "last_event_rank")
    private Integer lastEventRank;

    @Column(name = "last_event_type", length = 20)
    private String lastEventType;

    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    @Column(name = "deactivated_at")
    private LocalDateTime deactivatedAt;
}
