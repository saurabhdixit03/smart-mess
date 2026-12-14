package com.smartmess.backend.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartmess.backend.entity.Mess;

import jakarta.persistence.LockModeType;

public interface MessRepository extends JpaRepository<Mess, Long> {

    Optional<Mess> findByRegistrationCode(String registrationCode);

    /*
     * The locking lookup of one mess.
     *
     * <p>The mess row always exists, so the lock is always acquired.
     * It is the stable lock for the licence of a mess, because a
     * locking read of the licence row would lock nothing while the
     * licence does not exist yet, and two concurrent links to the
     * same mess would both create one.
     *
     * <p>A pessimistic read in InnoDB is a current read, so it sees
     * the latest committed data rather than the snapshot the calling
     * transaction started with.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT m
            FROM Mess m
            WHERE m.messId = :messId
            """)
    Optional<Mess> findByIdForUpdate(
            @Param("messId") Long messId
    );
}
