package com.smartmess.backend.service.impl;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.LicenseStatus;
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
 * licence status is read from the entity the caller already holds, so
 * no licence lock is needed here.
 */
@Service
@RequiredArgsConstructor
public class LicenseRevocationServiceImpl
        implements LicenseRevocationService {

    private final MessOwnerRepository messOwnerRepository;

    @Override
    @Transactional
    public void suspendForDeactivatedLicense(MessLicense license) {

        if (license == null) {
            return;
        }

        Optional<MessOwner> owner = ownerOf(license);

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
    public void restoreForReactivatedLicense(MessLicense license) {

        if (license == null) {
            return;
        }

        if (license.getLicenseStatus() != LicenseStatus.ACTIVE) {
            /*
             * The licence is not active, so the owner is not
             * restored. A licence that is still deactivated grants
             * nothing.
             */
            return;
        }

        Optional<MessOwner> owner = ownerOf(license);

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

    private Optional<MessOwner> ownerOf(MessLicense license) {

        Mess mess = license.getMess();

        if (mess == null) {
            return Optional.empty();
        }

        return messOwnerRepository.findByMess_MessIdForUpdate(
                mess.getMessId()
        );
    }
}
