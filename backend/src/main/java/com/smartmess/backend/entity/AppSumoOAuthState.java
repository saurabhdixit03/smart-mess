package com.smartmess.backend.entity;

import java.time.LocalDateTime;

import com.smartmess.backend.common.BaseEntity;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;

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
 * A short-lived OAuth state value used to protect the AppSumo OAuth
 * callback against CSRF and to associate a pending account linking
 * attempt with a Mess or owner.
 *
 * <p>Only a SHA-256 hash of the state value is stored, never the value
 * itself, so a leaked row cannot be replayed as a valid callback.
 *
 * <p>The state is single use. {@code consumedAt} is set on the first
 * successful redemption and {@code expiresAt} bounds the validity
 * window.
 */
@Entity
@Table(
        name = "appsumo_oauth_states",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_appsumo_oauth_states_state_hash",
                        columnNames = "state_hash"
                )
        },
        indexes = {
                @Index(
                        name = "idx_appsumo_oauth_states_expires",
                        columnList = "expires_at"
                ),
                @Index(
                        name = "idx_appsumo_oauth_states_mess",
                        columnList = "mess_id"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
public class AppSumoOAuthState extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "appsumo_oauth_state_id")
    private Long appSumoOAuthStateId;

    /*
     * The outcome of the flow.
     *
     * <p>The outcome is recorded explicitly rather than being
     * inferred from the absence of data. Only CONFIRMED means the
     * licence was linked to the mess.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "flow_status", nullable = false, length = 20)
    private AppSumoOAuthFlowStatus flowStatus =
            AppSumoOAuthFlowStatus.PENDING;

    /*
     * The SHA-256 hex digest of the state value.
     *
     * The state value itself is never stored.
     */
    @Column(name = "state_hash", nullable = false, length = 64)
    private String stateHash;

    /*
     * The Mess this state links a licence to, when known.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mess_id")
    private Mess mess;

    /*
     * The owner this state links a licence to, when known.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mess_owner_id")
    private MessOwner messOwner;

    /*
     * The licence key this state is being linked to, stored only as
     * the keyed HMAC lookup hash.
     *
     * <p>The value is present only while the flow is STAGED. It is
     * cleared when the flow reaches CONFIRMED, EXPIRED or
     * SUPERSEDED, so its occupancy is bounded by the number of
     * in-flight flows rather than by the number of licences ever
     * linked.
     */
    @Column(name = "license_key_lookup_hash", length = 64)
    private String licenseKeyLookupHash;

    /*
     * The staged licence key, as an AES-256-GCM ciphertext.
     *
     * <p>The complete key is never stored in plaintext. The staged
     * key has to survive between the AppSumo callback and the
     * owner's confirmation, because the authorization code is single
     * use and the key cannot be re-derived from it.
     *
     * <p>The value is cleared when the flow reaches a terminal state.
     */
    @Column(
            name = "license_key_ciphertext",
            columnDefinition = "VARBINARY(512)"
    )
    private byte[] licenseKeyCiphertext;

    /*
     * The AppSumo license status as reported when the licence was
     * staged. Diagnostics and presentation only.
     */
    @Column(name = "staged_license_status", length = 20)
    private String stagedLicenseStatus;

    /*
     * The tier of the staged licence, when AppSumo reported one.
     *
     * <p>The OAuth licence response carries no tier. The tier comes
     * from the Licensing API, which is the only documented source.
     */
    @Column(name = "staged_license_tier")
    private Integer stagedLicenseTier;

    /*
     * When the licence was staged.
     *
     * <p>The value marks the flow as staged, which is what
     * distinguishes it from a flow that was created but has not
     * received its callback yet.
     */
    @Column(name = "staged_at")
    private LocalDateTime stagedAt;

    @Column(name = "redirect_uri", length = 500)
    private String redirectUri;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /*
     * Set on the first successful redemption of the state.
     */
    @Column(name = "consumed_at")
    private LocalDateTime consumedAt;
}
