package com.smartmess.backend.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartmess.backend.entity.AppSumoUnmatchedLicenseKey;

import jakarta.persistence.LockModeType;

public interface AppSumoUnmatchedLicenseKeyRepository
        extends JpaRepository<AppSumoUnmatchedLicenseKey, Long> {

    /*
     * The lookup of an unmatched key.
     *
     * The unique constraint on key_lookup_hash guarantees at most one
     * record per key.
     */
    Optional<AppSumoUnmatchedLicenseKey> findByKeyLookupHash(
            String keyLookupHash
    );

    /*
     * The unmatched keys that have not been reconciled yet.
     */
    List<AppSumoUnmatchedLicenseKey> findByReconciledAtIsNull();

    /*
     * Used inside a short transaction to read and update the ordering
     * watermark of an unmatched key, so that concurrent deliveries
     * for the same key cannot both advance it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT k
            FROM AppSumoUnmatchedLicenseKey k
            WHERE k.appSumoUnmatchedLicenseKeyId = :keyId
            """)
    Optional<AppSumoUnmatchedLicenseKey> findByIdForUpdate(
            @Param("keyId") Long keyId
    );
}
