package com.smartmess.backend.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartmess.backend.entity.AppSumoLicenseKey;

import jakarta.persistence.LockModeType;

public interface AppSumoLicenseKeyRepository
        extends JpaRepository<AppSumoLicenseKey, Long> {

    /*
     * The primary deterministic lookup. The unique constraint on
     * key_lookup_hash guarantees at most one key per hash.
     */
    Optional<AppSumoLicenseKey> findByKeyLookupHash(String keyLookupHash);

    boolean existsByKeyLookupHash(String keyLookupHash);

    /*
     * All key records of a licence, newest first, for key history.
     */
    java.util.List<AppSumoLicenseKey> findByMessLicense_LicenseIdOrderByCreatedAtDesc(
            Long messLicenseId
    );

    /*
     * The most recent key record of a licence.
     */
    Optional<AppSumoLicenseKey> findFirstByMessLicense_LicenseIdOrderByCreatedAtDesc(
            Long messLicenseId
    );

    /*
     * True when another key record names this key as the key it
     * replaced.
     *
     * This is how a superseded key is detected. Ordering the key
     * records by their creation time is not reliable, because a
     * replacement key is created in the same transaction as the key
     * it replaces and both therefore share a creation timestamp.
     */
    boolean existsByPrevLicenseKey_AppSumoLicenseKeyId(Long keyId);

    /*
     * Used inside a short transaction to read and update the per key
     * event ordering watermark so that concurrent webhook deliveries
     * cannot both win.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT k
            FROM AppSumoLicenseKey k
            WHERE k.appSumoLicenseKeyId = :keyId
            """)
    Optional<AppSumoLicenseKey> findByIdForUpdate(
            @Param("keyId") Long keyId
    );

    /*
     * The locking lookup of a key by its lookup hash.
     *
     * <p>A pessimistic read in InnoDB is a current read, so it sees
     * the latest committed data rather than the snapshot the calling
     * transaction started with. That is what lets the reconciliation
     * find a key that a concurrent transaction committed after the
     * caller took its snapshot.
     *
     * <p>This method acquires the key record lock. It must always be
     * acquired AFTER the unmatched record lock, never before it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT k
            FROM AppSumoLicenseKey k
            WHERE k.keyLookupHash = :keyLookupHash
            """)
    Optional<AppSumoLicenseKey> findByKeyLookupHashForUpdate(
            @Param("keyLookupHash") String keyLookupHash
    );
}
