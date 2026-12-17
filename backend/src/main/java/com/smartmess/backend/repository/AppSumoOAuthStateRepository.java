package com.smartmess.backend.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartmess.backend.entity.AppSumoOAuthState;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;

import jakarta.persistence.LockModeType;

public interface AppSumoOAuthStateRepository
        extends JpaRepository<AppSumoOAuthState, Long> {

    /*
     * The redemption lookup.
     *
     * Only the hash of the state value is stored, so the caller must
     * hash the presented value before querying.
     */
    Optional<AppSumoOAuthState> findByStateHash(String stateHash);

    boolean existsByStateHash(String stateHash);

    /*
     * The locking redemption lookup.
     *
     * <p>Used inside a short transaction so that two concurrent
     * redemptions of the same state cannot both proceed. The second
     * one blocks until the first has committed and then reads the
     * committed outcome.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s
            FROM AppSumoOAuthState s
            WHERE s.stateHash = :stateHash
            """)
    Optional<AppSumoOAuthState> findByStateHashForUpdate(
            @Param("stateHash") String stateHash
    );

    /*
     * The locking lookup of one flow by its identifier.
     *
     * <p>Used inside the confirmation transaction so that two
     * concurrent confirmations of the same flow cannot both proceed.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s
            FROM AppSumoOAuthState s
            WHERE s.appSumoOAuthStateId = :stateId
            """)
    Optional<AppSumoOAuthState> findByIdForUpdate(
            @Param("stateId") Long stateId
    );

    /*
     * The flows of one owner that are still actionable.
     *
     * <p>The caller holds the owner lock when it reads them, so two
     * concurrent starts for the same owner cannot both create an
     * actionable flow.
     */
    List<AppSumoOAuthState> findByMessOwner_MessOwnerIdAndFlowStatus(
            Long messOwnerId,
            AppSumoOAuthFlowStatus flowStatus
    );

    /*
     * The flows that are staged and have expired.
     *
     * <p>The staged licence of such a flow can no longer be
     * confirmed, because the flow is past its expiry.
     */
    List<AppSumoOAuthState> findByFlowStatusAndExpiresAtBefore(
            AppSumoOAuthFlowStatus flowStatus,
            LocalDateTime expiresAt
    );

    /*
     * The unbound staged flow of a licence.
     *
     * <p>A flow is unbound when no owner has claimed it yet. Such a
     * flow holds a licence that nobody has linked, and the customer
     * who activated it may still come back with it.
     *
     * <p>The lookup is made on the keyed lookup hash of the licence,
     * so the complete licence key never appears in the query.
     */
    Optional<AppSumoOAuthState> findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatus(
            String licenseKeyLookupHash,
            AppSumoOAuthFlowStatus flowStatus
    );

    /*
     * The locking lookup of the unbound staged flow of a licence.
     *
     * <p>It is used by the resumption, so that two concurrent
     * resumptions of the same licence cannot both issue a token.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s
            FROM AppSumoOAuthState s
            WHERE s.licenseKeyLookupHash = :licenseKeyLookupHash
              AND s.messOwner IS NULL
              AND s.flowStatus = :flowStatus
            """)
    Optional<AppSumoOAuthState>
            findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                    @Param("licenseKeyLookupHash")
                    String licenseKeyLookupHash,
                    @Param("flowStatus")
                    AppSumoOAuthFlowStatus flowStatus
            );
}
