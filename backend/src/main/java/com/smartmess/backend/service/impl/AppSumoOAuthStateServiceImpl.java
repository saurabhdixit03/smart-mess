package com.smartmess.backend.service.impl;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.entity.AppSumoOAuthState;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoOAuthStateRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoCustomerStage;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;
import com.smartmess.backend.service.AppSumoOAuthStateService;

/**
 * The state transitions of one AppSumo OAuth account linking flow.
 *
 * <h2>Lock order</h2>
 *
 * <p>Every transaction in this service acquires at most two locks, and
 * always in the same order:
 *
 * <ol>
 *   <li>the owner row, which always exists,</li>
 *   <li>the flow row.</li>
 * </ol>
 *
 * <p>The owner row is the stable per owner lock. Two concurrent
 * attempts for the same owner serialise on it, so they cannot both
 * leave an actionable flow behind. The flow row is always taken after
 * the owner row, so the two can never wait for each other.
 */
@Service
public class AppSumoOAuthStateServiceImpl
        implements AppSumoOAuthStateService {

    private static final int MASK_VISIBLE_CHARACTERS = 8;

    /*
     * The number of random bytes in a correlation ticket.
     *
     * <p>Thirty two bytes is 256 bits of entropy. The ticket is
     * single use and short lived, so it does not need to be long
     * lived, but it must not be guessable.
     */
    private static final int TICKET_BYTES = 32;

    private final AppSumoOAuthStateRepository stateRepository;

    private final MessOwnerRepository messOwnerRepository;

    private final AppSumoLicenseKeyCipher cipher;

    private final AppSumoProperties properties;

    private final SecureRandom secureRandom = new SecureRandom();

    private final Clock clock;

    public AppSumoOAuthStateServiceImpl(
            AppSumoOAuthStateRepository stateRepository,
            MessOwnerRepository messOwnerRepository,
            AppSumoLicenseKeyCipher cipher,
            AppSumoProperties properties,
            Clock clock) {

        this.stateRepository = stateRepository;
        this.messOwnerRepository = messOwnerRepository;
        this.cipher = cipher;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Generates a cryptographically secure correlation ticket.
     */
    private String generateTicket() {

        byte[] bytes = new byte[TICKET_BYTES];

        secureRandom.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    @Override
    @Transactional
    public AppSumoOAuthService.AppSumoLinkStart start(Long ownerId) {

        /*
         * The owner row is locked first. It always exists, so the
         * lock is always acquired, and two concurrent attempts for
         * the same owner serialise here.
         */
        MessOwner owner = messOwnerRepository
                .findByIdForUpdate(ownerId)
                .orElseThrow(() -> new BusinessException(
                        "The mess owner could not be found."
                ));

        /*
         * Any earlier flow of this owner that is still actionable is
         * superseded. The newest attempt is the one the owner means.
         */
        supersedeActionableFlows(ownerId, null);

        String ticket = generateTicket();

        LocalDateTime expiresAt = LocalDateTime.now(clock)
                .plusMinutes(
                        properties.getOauthStateExpirationMinutes()
                );

        AppSumoOAuthState state = new AppSumoOAuthState();

        state.setStateHash(cipher.stateHash(ticket));
        state.setFlowStatus(AppSumoOAuthFlowStatus.PENDING);
        state.setMessOwner(owner);
        state.setMess(owner.getMess());
        state.setRedirectUri(properties.getRedirectUri());
        state.setExpiresAt(expiresAt);

        stateRepository.save(state);

        return new AppSumoOAuthService.AppSumoLinkStart(
                ticket,
                expiresAt
        );
    }

    @Override
    @Transactional
    public AppSumoStagedLicense stage(
            String ticket,
            String licenseKey,
            String status,
            Integer tier) {

        String stateHash = cipher.stateHash(ticket);

        /*
         * The flow row is READ first, without a lock, to find out
         * which owner it belongs to.
         *
         * <p>The lock itself is taken later, after the owner row. A
         * start takes the owner row first and then updates the flow
         * rows of the owner, so a callback that took the flow row
         * first and then wanted the owner row would deadlock with it.
         * Reading the flow row without a lock breaks the cycle.
         */
        AppSumoOAuthState read = stateRepository
                .findByStateHash(stateHash)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo linking request could not be "
                                + "identified. Please start again."
                ));

        /*
         * The owner row is locked FIRST, which is the order every
         * transaction in this service uses. The owner row always
         * exists, so the lock is always acquired.
         */
        Long ownerId = read.getMessOwner().getMessOwnerId();

        messOwnerRepository.findByIdForUpdate(ownerId)
                .orElseThrow(() -> new BusinessException(
                        "The mess owner could not be found."
                ));

        /*
         * The flow row is locked now, so two concurrent callbacks for
         * the same ticket cannot both stage. The status is re-read
         * under the lock, because a start that ran in between may
         * have superseded this flow.
         */
        AppSumoOAuthState state = stateRepository
                .findByStateHashForUpdate(stateHash)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo linking request could not be "
                                + "identified. Please start again."
                ));

        if (state.getFlowStatus() == AppSumoOAuthFlowStatus.STAGED) {
            /*
             * The licence is already staged. The authorization code is
             * single use, so a second callback cannot exchange it
             * again. The staged licence is returned unchanged.
             */
            return toStagedLicense(state);
        }

        if (state.getFlowStatus() != AppSumoOAuthFlowStatus.PENDING) {
            throw new BusinessException(
                    "This AppSumo linking request is no longer valid. "
                            + "Please start again."
            );
        }

        if (isExpired(state)) {
            throw new BusinessException(
                    "This AppSumo linking request has expired. "
                            + "Please start again."
            );
        }

        /*
         * A flow of this owner that is already actionable is
         * superseded, so that only one flow of an owner is ever
         * actionable.
         */
        supersedeActionableFlows(
                state.getMessOwner().getMessOwnerId(),
                state.getAppSumoOAuthStateId()
        );

        state.setFlowStatus(AppSumoOAuthFlowStatus.STAGED);
        state.setLicenseKeyCiphertext(cipher.encrypt(licenseKey));
        state.setLicenseKeyLookupHash(cipher.lookupHash(licenseKey));
        state.setStagedLicenseStatus(status);
        state.setStagedLicenseTier(tier);
        state.setStagedAt(LocalDateTime.now(clock));

        return toStagedLicense(state);
    }

    @Override
    @Transactional
    public AppSumoCustomerStage stageForCustomer(
            String licenseKey,
            String status,
            Integer tier) {

        /*
         * AppSumo started the flow, so there is no owner to lock and
         * no earlier flow to supersede. The flow is created already
         * staged, because the licence is retrieved by the callback
         * itself and the authorization code cannot be exchanged a
         * second time.
         */
        String handoffToken = generateTicket();

        LocalDateTime expiresAt = LocalDateTime.now(clock)
                .plusMinutes(
                        properties.getOauthStateExpirationMinutes()
                );

        AppSumoOAuthState state = new AppSumoOAuthState();

        state.setStateHash(cipher.stateHash(handoffToken));
        state.setFlowStatus(AppSumoOAuthFlowStatus.STAGED);
        state.setRedirectUri(properties.getRedirectUri());
        state.setExpiresAt(expiresAt);
        state.setLicenseKeyCiphertext(cipher.encrypt(licenseKey));
        state.setLicenseKeyLookupHash(cipher.lookupHash(licenseKey));
        state.setStagedLicenseStatus(status);
        state.setStagedLicenseTier(tier);
        state.setStagedAt(LocalDateTime.now(clock));

        stateRepository.save(state);

        return new AppSumoOAuthService.AppSumoCustomerStage(
                handoffToken,
                state.getAppSumoOAuthStateId(),
                expiresAt
        );
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long bindToOwner(
            String handoffToken,
            Long ownerId,
            Long messId) {

        String stateHash = cipher.stateHash(handoffToken);

        /*
         * The flow row is READ first, without a lock, to find out
         * whether the flow is still usable.
         *
         * <p>The lock itself is taken later, after the owner row. A
         * start takes the owner row first and then updates the flow
         * rows of the owner, so a binding that took the flow row
         * first and then wanted the owner row would deadlock with it.
         * Reading the flow row without a lock breaks the cycle.
         */
        AppSumoOAuthState read = stateRepository
                .findByStateHash(stateHash)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo activation could not be found. "
                                + "Please start again."
                ));

        if (read.getMessOwner() != null) {
            /*
             * The flow is already bound. A token is single use, so a
             * second redemption is refused. Nothing about the flow is
             * revealed.
             */
            throw new BusinessException(
                    "This AppSumo activation has already been used."
            );
        }

        if (read.getFlowStatus() != AppSumoOAuthFlowStatus.STAGED) {
            throw new BusinessException(
                    "This AppSumo activation is no longer valid. "
                            + "Please start again."
            );
        }

        /*
         * The owner row is locked FIRST, which is the order every
         * transaction in this service uses. The owner row always
         * exists, so the lock is always acquired.
         */
        MessOwner owner = messOwnerRepository
                .findByIdForUpdate(ownerId)
                .orElseThrow(() -> new BusinessException(
                        "The mess owner could not be found."
                ));

        /*
         * The mess of the authenticated owner is the only mess the
         * licence may be linked to. The check runs before anything is
         * written, so that a mismatched request cannot consume the
         * activation.
         */
        if (messId != null && !messId.equals(owner.getMess().getMessId())) {
            throw new BusinessException(
                    "The AppSumo activation does not belong to this "
                            + "account."
            );
        }

        /*
         * The flow row is locked now, so two concurrent redemptions
         * of the same token cannot both bind it. The status is
         * re-read under the lock, because another redemption may have
         * bound the flow in the meantime.
         */
        AppSumoOAuthState state = stateRepository
                .findByStateHashForUpdate(stateHash)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo activation could not be found. "
                                + "Please start again."
                ));

        if (state.getMessOwner() != null) {
            throw new BusinessException(
                    "This AppSumo activation has already been used."
            );
        }

        if (state.getFlowStatus() != AppSumoOAuthFlowStatus.STAGED) {
            throw new BusinessException(
                    "This AppSumo activation is no longer valid. "
                            + "Please start again."
            );
        }

        if (isExpired(state)) {
            throw new BusinessException(
                    "This AppSumo activation has expired. "
                            + "Please start again."
            );
        }

        if (state.getLicenseKeyCiphertext() == null) {
            throw new BusinessException(
                    "This AppSumo activation is no longer valid. "
                            + "Please start again."
            );
        }

        /*
         * Any earlier actionable flow of that owner is superseded, so
         * that only one flow of an owner is ever actionable.
         */
        supersedeActionableFlows(ownerId, state.getAppSumoOAuthStateId());

        state.setMessOwner(owner);
        state.setMess(owner.getMess());

        return state.getAppSumoOAuthStateId();
    }

    @Override
    @Transactional
    public AppSumoCustomerStage reissueHandoffToken(
            Long stateId,
            String licenseKey) {

        /*
         * The flow row is locked, so two concurrent resumptions of
         * the same flow cannot both issue a token.
         */
        AppSumoOAuthState state = stateRepository
                .findByIdForUpdate(stateId)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo activation could not be found. "
                                + "Please start again."
                ));

        if (state.getFlowStatus() != AppSumoOAuthFlowStatus.STAGED) {
            /*
             * The flow is not staged, so there is no licence to
             * resume. A confirmed flow was already linked, and an
             * expired or superseded flow no longer holds a licence.
             */
            throw new BusinessException(
                    "This AppSumo activation is no longer valid. "
                            + "Please start again."
            );
        }

        if (state.getLicenseKeyCiphertext() == null) {
            throw new BusinessException(
                    "This AppSumo activation is no longer valid. "
                            + "Please start again."
            );
        }

        /*
         * The licence that is staged on the flow must be the licence
         * the caller authorised against AppSumo.
         *
         * <p>The comparison is made on the keyed lookup hash, so the
         * complete licence key never has to be compared in clear
         * text, and a caller who authorised a different AppSumo
         * account cannot obtain a token for this flow.
         */
        String stagedLookupHash = state.getLicenseKeyLookupHash();

        if (stagedLookupHash == null
                || !stagedLookupHash.equals(
                        cipher.lookupHash(licenseKey))) {

            /*
             * Nothing about the staged licence is revealed. The
             * caller authorised a different AppSumo account, so this
             * flow does not belong to them.
             */
            throw new BusinessException(
                    "The AppSumo activation does not belong to this "
                            + "account."
            );
        }

        /*
         * The flow is extended, so that a customer who takes longer
         * than the original window still has time to sign up or log
         * in.
         */
        LocalDateTime expiresAt = LocalDateTime.now(clock)
                .plusMinutes(
                        properties.getOauthStateExpirationMinutes()
                );

        state.setExpiresAt(expiresAt);

        /*
         * The hash of the previous token is overwritten. The previous
         * credential is therefore dead the moment the new token
         * exists, and it cannot be redeemed afterwards.
         *
         * <p>Only the hash of the new token is stored. The token
         * itself is returned to the caller, which delivers it to the
         * browser in the URL fragment.
         */
        String handoffToken = generateTicket();

        state.setStateHash(cipher.stateHash(handoffToken));

        return new AppSumoCustomerStage(
                handoffToken,
                state.getAppSumoOAuthStateId(),
                expiresAt
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirmInCurrentTransaction(Long stateId) {

        /*
         * The propagation is mandatory, so the method refuses to run
         * without a transaction. The confirmation has to be committed
         * together with the licence, or a concurrent confirmation
         * could find the flow confirmed before the licence existed.
         */
        AppSumoOAuthState state = stateRepository
                .findByIdForUpdate(stateId)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo linking request could not be "
                                + "found."
                ));

        terminate(state, AppSumoOAuthFlowStatus.CONFIRMED);
    }

    @Override
    @Transactional
    public int clearExpiredStagedFlows() {

        List<AppSumoOAuthState> expired =
                stateRepository.findByFlowStatusAndExpiresAtBefore(
                        AppSumoOAuthFlowStatus.STAGED,
                        LocalDateTime.now(clock)
                );

        int cleared = 0;

        for (AppSumoOAuthState state : expired) {

            if (cleared >= 200) {
                break;
            }

            terminate(state, AppSumoOAuthFlowStatus.EXPIRED);

            cleared++;
        }

        return cleared;
    }

    /**
     * Marks every actionable flow of an owner as superseded.
     *
     * <p>The staged material of a superseded flow is cleared, so that
     * a staged licence never occupies the lookup hash of a flow that
     * can no longer be confirmed.
     *
     * @param ownerId  the owner whose flows are superseded.
     * @param exceptId a flow that is kept, or null.
     */
    public void supersedeActionableFlows(
            Long ownerId,
            Long exceptId) {

        List<AppSumoOAuthState> actionable = new ArrayList<>();

        actionable.addAll(
                stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                        ownerId,
                        AppSumoOAuthFlowStatus.PENDING
                )
        );

        actionable.addAll(
                stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                        ownerId,
                        AppSumoOAuthFlowStatus.STAGED
                )
        );

        for (AppSumoOAuthState state : actionable) {

            if (exceptId != null
                    && exceptId.equals(
                            state.getAppSumoOAuthStateId())) {
                continue;
            }

            terminate(state, AppSumoOAuthFlowStatus.SUPERSEDED);
        }
    }

    /**
     * Moves a flow into a terminal state and clears its staged
     * material.
     *
     * <p>The staged lookup hash is cleared here. It holds a value only
     * while a flow is actionable, which keeps its occupancy bounded
     * and stops a stale row from blocking a later attempt.
     */
    private void terminate(
            AppSumoOAuthState state,
            AppSumoOAuthFlowStatus terminalStatus) {

        state.setFlowStatus(terminalStatus);
        state.setConsumedAt(LocalDateTime.now(clock));
        state.setLicenseKeyLookupHash(null);
        state.setLicenseKeyCiphertext(null);
        state.setStagedLicenseStatus(null);
        state.setStagedLicenseTier(null);
    }

    private boolean isExpired(AppSumoOAuthState state) {

        return state.getExpiresAt() == null
                || !state.getExpiresAt()
                        .isAfter(LocalDateTime.now(clock));
    }

    private AppSumoStagedLicense toStagedLicense(
            AppSumoOAuthState state) {

        return new AppSumoStagedLicense(
                state.getAppSumoOAuthStateId(),
                maskKey(),
                state.getStagedLicenseStatus(),
                state.getStagedLicenseTier(),
                state.getStagedAt(),
                state.getExpiresAt()
        );
    }

    /**
     * Masks the staged license key.
     *
     * <p>The complete key is never returned to a client. Only a
     * masked form is shown, so that a screen can identify the licence
     * without the key ever leaving the server.
     */
    private String maskKey() {

        StringBuilder builder = new StringBuilder();

        for (int index = 0; index < MASK_VISIBLE_CHARACTERS; index++) {
            builder.append('*');
        }

        return builder.toString();
    }
}
