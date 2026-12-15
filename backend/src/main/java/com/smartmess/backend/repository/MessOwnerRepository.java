package com.smartmess.backend.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.MessOwnerStatus;

import jakarta.persistence.LockModeType;

@Repository
public interface MessOwnerRepository extends JpaRepository<MessOwner, Long> {

    boolean existsByMobileNumber(String mobileNumber);

    boolean existsByEmail(String email);

    Optional<MessOwner> findByMobileNumber(String mobileNumber);

    Optional<MessOwner> findByEmail(String email);

    Optional<MessOwner> findByMessOwnerIdAndStatus(
            Long messOwnerId,
            MessOwnerStatus status
    );

    /*
     * The locking lookup of one owner.
     *
     * <p>The owner row always exists, so the lock is always
     * acquired. It is the stable per owner lock that serialises
     * concurrent AppSumo linking attempts, so that two of them
     * cannot both leave an actionable flow behind.
     *
     * <p>A pessimistic read in InnoDB is a current read, so it sees
     * the latest committed data rather than the snapshot the calling
     * transaction started with.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o
            FROM MessOwner o
            WHERE o.messOwnerId = :ownerId
            """)
    Optional<MessOwner> findByIdForUpdate(
            @Param("ownerId") Long ownerId
    );

    /*
     * The locking lookup of the owner of a mess.
     *
     * <p>Used by the revocation of a licence. The owner row is locked
     * so that a suspension and a restoration cannot interleave, and so
     * that the status that is read is the committed one.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o
            FROM MessOwner o
            WHERE o.mess.messId = :messId
            """)
    Optional<MessOwner> findByMess_MessIdForUpdate(
            @Param("messId") Long messId
    );

    /**
     * The owner of a mess.
     *
     * <p>Used to read the owner of a mess without taking a lock, for
     * example to check whether an account is suspended.
     */
    Optional<MessOwner> findByMess_MessId(Long messId);
}