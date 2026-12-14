package com.smartmess.backend.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseProvider;

import jakarta.persistence.LockModeType;

public interface MessLicenseRepository
        extends JpaRepository<MessLicense, Long> {

    /*
     * The mess_id unique constraint guarantees at most one licence
     * per Mess.
     */
    Optional<MessLicense> findByMess_MessId(Long messId);

    Optional<MessLicense> findByMess_MessIdAndProvider(
            Long messId,
            LicenseProvider provider
    );

    boolean existsByMess_MessId(Long messId);

    /*
     * The locking lookup of the licence of a mess.
     *
     * <p>A pessimistic read in InnoDB is a current read, so it sees
     * the latest committed data rather than the snapshot the calling
     * transaction started with. A plain read would let a concurrent
     * link that committed after the snapshot go unnoticed, and two
     * links to the same mess would both create a licence.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT l
            FROM MessLicense l
            WHERE l.mess.messId = :messId
            """)
    Optional<MessLicense> findByMess_MessIdForUpdate(
            @Param("messId") Long messId
    );

    /*
     * The locking lookup of one licence by its identifier.
     *
     * <p>Used when the licence is reached through its key, so that
     * the licence row is locked after the key row. The webhook path
     * writes the licence row, and a link that wrote a licence it had
     * read without this lock could overwrite a revocation that the
     * webhook committed in between.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT l
            FROM MessLicense l
            WHERE l.licenseId = :licenseId
            """)
    Optional<MessLicense> findByIdForUpdate(
            @Param("licenseId") Long licenseId
    );
}
