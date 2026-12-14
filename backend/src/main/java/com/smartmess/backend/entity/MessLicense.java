package com.smartmess.backend.entity;

import java.time.LocalDateTime;

import com.smartmess.backend.common.BaseEntity;
import com.smartmess.backend.enums.LicenseProvider;
import com.smartmess.backend.enums.LicenseStatus;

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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The commercial licensing relationship for one Mess.
 *
 * <p>Exactly one row exists per Mess. The licence is held by the Mess
 * tenant, not by an individual customer.
 *
 * <p>The license key is deliberately not stored on this entity. It is
 * held by {@link AppSumoLicenseKey} so that a key rotation on upgrade
 * or downgrade never overwrites the previous key.
 *
 * <p>The licence status is a commercial status and it is independent
 * of {@link MessOwnerStatus}. The two are separate concerns: the
 * licence says what the mess bought, and the owner status says whether
 * the account may be used. A deactivated licence suspends the owner,
 * and a reactivated licence restores an owner that the licence
 * suspended. It never restores an owner that was disabled by a person.
 */
@Entity
@Table(
        name = "mess_licenses",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_mess_licenses_mess",
                        columnNames = "mess_id"
                ),
                @UniqueConstraint(
                        name = "uk_mess_licenses_mess_provider",
                        columnNames = {
                                "mess_id",
                                "provider"
                        }
                )
        },
        indexes = {
                @Index(
                        name = "idx_mess_licenses_provider_status",
                        columnList = "provider, license_status"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
public class MessLicense extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "license_id")
    private Long licenseId;

    /*
     * Tenant Ownership
     *
     * The licence belongs to the Mess, which is the tenant root.
     */
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mess_id", nullable = false)
    private Mess mess;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private LicenseProvider provider = LicenseProvider.APPSUMO;

    @Enumerated(EnumType.STRING)
    @Column(name = "license_status", nullable = false, length = 20)
    private LicenseStatus licenseStatus = LicenseStatus.INACTIVE;

    /*
     * The purchased tier.
     *
     * The tier limits themselves are resolved in a later milestone.
     */
    @Column(name = "tier_code", length = 50)
    private String tierCode;

    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    @Column(name = "deactivated_at")
    private LocalDateTime deactivatedAt;
}
