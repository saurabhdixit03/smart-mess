package com.smartmess.backend.service.impl;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.MessOwnerStatus;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.service.LicenseRevocationService;

import lombok.RequiredArgsConstructor;

/**
 * Suspends and restores the owner of a mess when its licence is
 * revoked or reactivated.
 *
 * <p>The suspension is a status change and nothing else. No customer
 * data is read, written or deleted, so a refunded licence leaves the
 * data of the mess exactly where it was.
 *
 * <h2>Why this service locks only the owner row</h2>
 *
 * <p>This service is called from the webhook, from the linking path
 * and from the reconciliation. Those paths already hold the licence
 * row lock, and the linking path holds the key row lock as well.
 *
 * <p>Locking the owner row here would place it after the key row in
 * those paths, while the OAuth confirmation takes the owner row
 * before the key row. Two transactions that hold the two rows in
 * opposite orders would deadlock.
 *
 * <p>The service therefore locks the owner row and nothing else. The
 * owner row is the last row of the canonical order, so a transaction
 * that already holds the key and licence rows can take it safely. The
 * licence is read without a lock, so that no licence lock is needed
 * here.
 *
 * <h2>Why the suspension has two variants</h2>
 *
 * <p>The methods that join the caller's transaction are the ones that
 * are called from the transaction that changed the licence. That
 * transaction may already hold the owner row, so a transaction of its
 * own would wait for a lock that its own caller holds.
 *
 * <p>The after commit callback is the exception. It runs while the
 * transaction that produced the licence is completing, and a method
 * that joined that transaction would run its locking read on a
 * transaction that has already committed. That path therefore uses
 * the variant that opens a transaction of its own.
 */
@Service
@RequiredArgsConstructor
public class LicenseRevocationServiceImpl
        implements LicenseRevocationService {

    private final MessOwnerRepository messOwnerRepository;

    @Override
    @Transactional
    public void suspendForDeactivatedLicense(Long messId) {

        applySuspension(messId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void suspendForDeactivatedLicenseInOwnTransaction(
            Long messId) {

        applySuspension(messId);
    }

    /**
     * Suspends the owner of a mess whose licence was revoked.
     *
     * <p>The method does not open a transaction of its own. It is
     * called from the transaction that changed the licence, and that
     * transaction may already hold the owner row. A transaction of
     * its own would wait for a lock that its own caller holds.
     */
    private void applySuspension(Long messId) {

        if (messId == null) {
            return;
        }

        Optional<MessOwner> owner = ownerOf(messId);

        if (owner.isEmpty()) {
            /*
             * A mess without an owner cannot be suspended. There is
             * nothing to suspend and nothing that could log in.
             */
            return;
        }

        MessOwner messOwner = owner.get();

        if (messOwner.getStatus() == MessOwnerStatus.SUSPENDED) {
            /*
             * The owner is already suspended by the licence. The
             * suspension is idempotent, so that a repeated delivery
             * does not change anything.
             */
            return;
        }

        if (messOwner.getStatus() == MessOwnerStatus.INACTIVE) {
            /*
             * The owner was disabled administratively. The licence does
             * not overwrite that, because a person decided it and only
             * a person may undo it.
             */
            return;
        }

        messOwner.setStatus(MessOwnerStatus.SUSPENDED);

        messOwnerRepository.save(messOwner);
    }

    @Override
    @Transactional
    public void restoreForReactivatedLicense(Long messId) {

        if (messId == null) {
            return;
        }

        Optional<MessOwner> owner = ownerOf(messId);

        if (owner.isEmpty()) {
            return;
        }

        MessOwner messOwner = owner.get();

        if (messOwner.getStatus() == MessOwnerStatus.ACTIVE) {
            return;
        }

        if (messOwner.getStatus() == MessOwnerStatus.INACTIVE) {
            /*
             * The owner was disabled administratively. A reactivation
             * of the licence does not enable it, because a person
             * disabled it and only a person may undo that.
             */
            return;
        }

        /*
         * The owner was suspended by the licence, so the
         * reactivation restores it. The data of the mess was never
         * touched, so the mess continues with the customers, the bills
         * and the meal records it had.
         */
        messOwner.setStatus(MessOwnerStatus.ACTIVE);

        messOwnerRepository.save(messOwner);
    }

    private Optional<MessOwner> ownerOf(Long messId) {

        return messOwnerRepository.findByMess_MessIdForUpdate(messId);
    }
}
