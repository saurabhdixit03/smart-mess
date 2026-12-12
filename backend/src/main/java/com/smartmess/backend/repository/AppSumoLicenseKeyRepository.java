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
}
