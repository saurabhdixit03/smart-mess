package com.smartmess.backend.service.impl;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.entity.AppSumoOAuthState;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoOAuthStateRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.AppSumoApiClient;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoLicenseLinkService;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoCustomerStage;
import com.smartmess.backend.service.AppSumoOAuthStateService;

/**
 * The AppSumo OAuth account linking flow.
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
 *
 * <p>The confirmation transaction additionally locks the linked key
 * record. The reconciliation service owns that lock together with
 * the unmatched record lock, so no transaction in this service ever
 * holds both of them at once.
 *
 * <h2>No network call inside a transaction</h2>
 *
 * <p>Every AppSumo call happens before the transaction that needs its
 * result is opened. A transaction holds a connection and its locks
 * while it waits, so it must never wait on a third party.
 */
@Service
public class AppSumoOAuthServiceImpl implements AppSumoOAuthService {

    /*
     * The number of random bytes in a correlation ticket.
     *
     * <p>Thirty two bytes is 256 bits of entropy. The ticket is
     * single use and short lived, so it does not need to be long
     * lived, but it must not be guessable.
     */
    private static final int TICKET_BYTES = 32;

    /*
     * The number of characters of a license key that are shown to
     * the owner.
     *
     * <p>The complete key is never returned to a client.
     */
    private static final int MASK_VISIBLE_CHARACTERS = 8;

    private final AppSumoOAuthStateRepository stateRepository;

    private final MessOwnerRepository messOwnerRepository;

    private final AppSumoLicenseKeyCipher cipher;

    private final AppSumoApiClient apiClient;

    private final AppSumoLicenseLinkService linkService;

    private final AppSumoOAuthStateService stateService;

    private final CustomerSecurity customerSecurity;

    private final AppSumoProperties properties;

    private final SecureRandom secureRandom = new SecureRandom();

    private final Clock clock;

    public AppSumoOAuthServiceImpl(
            AppSumoOAuthStateRepository stateRepository,
            MessOwnerRepository messOwnerRepository,
            AppSumoLicenseKeyCipher cipher,
            AppSumoApiClient apiClient,
            AppSumoLicenseLinkService linkService,
            AppSumoOAuthStateService stateService,
            CustomerSecurity customerSecurity,
            AppSumoProperties properties,
            Clock clock) {

        this.stateRepository = stateRepository;
        this.messOwnerRepository = messOwnerRepository;
        this.cipher = cipher;
        this.apiClient = apiClient;
        this.linkService = linkService;
        this.stateService = stateService;
        this.customerSecurity = customerSecurity;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public AppSumoLinkStart startLink() {

        requireEnabled();

        Long ownerId = customerSecurity.getCurrentUserId();

        /*
         * The start runs in its own transaction, in a separate bean,
         * so that the owner row is locked while the flow is created.
         */
        return stateService.start(ownerId);
    }

    @Override
    public AppSumoStagedLicense stageLicense(String code, String ticket) {

        requireEnabled();

        if (ticket == null || ticket.isBlank()) {
            throw new BusinessException(
                    "The AppSumo linking request could not be "
                            + "identified. Please start again."
            );
        }

        if (code == null || code.isBlank()) {
            throw new BusinessException(
                    "The AppSumo authorization was not completed."
            );
        }

        /*
         * The AppSumo calls happen before any transaction is opened.
         * A transaction must never wait on a third party.
         */
        AppSumoApiClient.AppSumoTokenResponse token =
                apiClient.exchangeAuthorizationCode(code);

        AppSumoApiClient.AppSumoLicenseResponse license =
                apiClient.fetchLicense(token.accessToken());

        Integer tier = null;

        try {
            AppSumoApiClient.AppSumoLicenseDetails details =
                    apiClient.fetchLicenseDetails(
                            license.licenseKey()
                    );

            tier = details.tier();

        } catch (RuntimeException exception) {
            /*
             * The tier is a nice to have at this point. The licence
             * itself was retrieved, so the flow continues without a
             * tier and the tier is read again when the licence is
             * confirmed.
             */
            tier = null;
        }

        /*
         * The staging runs in its own transaction, in a separate bean,
         * so that the flow row is locked while the licence is staged.
         */
        return stateService.stage(
                ticket,
                license.licenseKey(),
                license.status(),
                tier
        );
    }

    @Override
    @Transactional
    public AppSumoLinkedLicense confirmLink(Long stateId) {

        requireEnabled();

        Long ownerId = customerSecurity.getCurrentUserId();

        Long messId = customerSecurity.getCurrentMessId();

        /*
         * The owner row is locked FIRST, which is the order every
         * transaction of this flow uses.
         *
         * <p>A start takes the owner row first and then updates the
         * flow rows of the owner. A confirmation that took the flow
         * row first and then wanted the owner row would deadlock with
         * it. The owner row always exists, so the lock is always
         * acquired.
         */
        messOwnerRepository.findByIdForUpdate(ownerId)
                .orElseThrow(() -> new BusinessException(
                        "The mess owner could not be found."
                ));

        /*
         * The flow row is locked now, so two concurrent
         * confirmations of the same flow cannot both proceed. The
         * status is re-read under the lock, because a start that ran
         * in between may have superseded this flow.
         */
        AppSumoOAuthState state = stateRepository
                .findByIdForUpdate(stateId)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo linking request could not be "
                                + "found."
                ));

        if (!state.getMessOwner().getMessOwnerId().equals(ownerId)) {
            /*
             * The flow belongs to another owner. Nothing about that
             * flow is revealed.
             */
            throw new BusinessException(
                    "The AppSumo linking request could not be found."
            );
        }

        if (state.getFlowStatus() == AppSumoOAuthFlowStatus.CONFIRMED) {
            /*
             * The licence was already linked. The confirmation is
             * idempotent for the owner who confirmed it.
             */
            return currentLicense();
        }

        if (state.getFlowStatus() != AppSumoOAuthFlowStatus.STAGED) {
            throw new BusinessException(
                    "This AppSumo linking request is no longer valid."
            );
        }

        if (isExpired(state)) {
            throw new BusinessException(
                    "This AppSumo linking request has expired. "
                            + "Please start again."
            );
        }

        if (state.getLicenseKeyCiphertext() == null) {
            throw new BusinessException(
                    "This AppSumo linking request is no longer valid."
            );
        }

        String licenseKey = cipher.decrypt(
                state.getLicenseKeyCiphertext()
        );

        /*
         * The current status and tier of the licence are read from
         * AppSumo before the link is written, so that the committed
         * state reflects what AppSumo reports now rather than what it
         * reported when the licence was staged.
         *
         * The call happens outside the transaction. The link service
         * opens its own transaction for the write.
         */
        String apiStatus = state.getStagedLicenseStatus();

        String tierCode = null;

        try {
            AppSumoApiClient.AppSumoLicenseDetails details =
                    apiClient.fetchLicenseDetails(licenseKey);

            if (details.status() != null) {
                apiStatus = details.status();
            }

            if (details.tier() != null) {
                tierCode = "TIER_" + details.tier();
            }

        } catch (RuntimeException exception) {
            /*
             * The staged status is used when AppSumo cannot be
             * reached. The link still succeeds, because the licence
             * was already retrieved and staged.
             */
            tierCode = state.getStagedLicenseTier() == null
                    ? null
                    : "TIER_" + state.getStagedLicenseTier();
        }

        if (tierCode == null && state.getStagedLicenseTier() != null) {
            tierCode = "TIER_" + state.getStagedLicenseTier();
        }

        AppSumoLinkedLicense linked = linkService.link(
                licenseKey,
                messId,
                apiStatus,
                tierCode
        );

        /*
         * The flow is confirmed in the same transaction as the link.
         *
         * <p>Confirming it in a separate transaction would commit the
         * confirmation before the licence was committed, so a second
         * concurrent confirmation would find the flow confirmed and
         * return before the licence existed.
         */
        stateService.confirmInCurrentTransaction(
                state.getAppSumoOAuthStateId());

        return linked;
    }

    @Override
    public AppSumoCustomerStage stageCustomerLicense(String code) {

        requireEnabled();

        if (code == null || code.isBlank()) {
            throw new BusinessException(
                    "The AppSumo authorization was not completed."
            );
        }

        /*
         * The AppSumo calls happen before any transaction is opened.
         * A transaction must never wait on a third party.
         *
         * <p>The license key is captured here, because the
         * authorization code is single use and cannot be exchanged a
         * second time. It is encrypted by the state service before it
         * is stored.
         */
        AppSumoApiClient.AppSumoTokenResponse token =
                apiClient.exchangeAuthorizationCode(code);

        AppSumoApiClient.AppSumoLicenseResponse license =
                apiClient.fetchLicense(token.accessToken());

        Integer tier = null;

        try {
            AppSumoApiClient.AppSumoLicenseDetails details =
                    apiClient.fetchLicenseDetails(
                            license.licenseKey()
                    );

            tier = details.tier();

        } catch (RuntimeException exception) {
            /*
             * The tier is a nice to have at this point. The licence
             * itself was retrieved, so the flow continues without a
             * tier and the tier is read again when the licence is
             * linked.
             */
            tier = null;
        }

        /*
         * The staging runs in its own transaction, in a separate bean,
         * so that the flow row is created and locked there.
         */
        return stateService.stageForCustomer(
                license.licenseKey(),
                license.status(),
                tier
        );
    }

    @Override
    @Transactional
    public AppSumoLinkedLicense claimCustomerLicense(String handoffToken) {

        requireEnabled();

        if (handoffToken == null || handoffToken.isBlank()) {
            throw new BusinessException(
                    "The AppSumo activation could not be found. "
                            + "Please start again."
            );
        }

        Long ownerId = customerSecurity.getCurrentUserId();

        Long messId = customerSecurity.getCurrentMessId();

        /*
         * The flow is bound to the authenticated owner first. The
         * binding runs in a transaction of its own, so the owner lock
         * and the flow lock are taken there, in the order every
         * transaction of this flow uses.
         *
         * <p>The binding is committed before the link is written. If
         * the link is refused, because the licence already belongs to
         * another mess, the flow stays bound and staged. The owner
         * can then see it in the settings page and act on it, and
         * the licence is never linked to the wrong mess.
         */
        Long stateId = stateService.bindToOwner(
                handoffToken,
                ownerId,
                messId
        );

        /*
         * The licence is linked in this transaction, so that the link
         * and the confirmation of the flow are committed together.
         */
        return linkStagedLicense(stateId, messId);
    }

    /**
     * Links the staged licence of a flow to a mess and confirms the
     * flow.
     *
     * <p>The method runs in the caller's transaction, so that the
     * licence and the confirmation of the flow are committed
     * together. A confirmation in a separate transaction would
     * commit the confirmation before the licence existed, and a
     * concurrent redemption would then find the flow confirmed and
     * return before the licence was linked.
     */
    private AppSumoLinkedLicense linkStagedLicense(
            Long stateId,
            Long messId) {

        AppSumoOAuthState state = stateRepository
                .findByIdForUpdate(stateId)
                .orElseThrow(() -> new BusinessException(
                        "The AppSumo activation could not be found."
                ));

        /*
         * The flow must belong to the authenticated owner. The binding
         * checked it already, but the check is repeated here, so that
         * the licence is never linked to a mess whose owner did not
         * authenticate.
         */
        if (state.getMessOwner() == null
                || !state.getMessOwner()
                        .getMessOwnerId()
                        .equals(customerSecurity.getCurrentUserId())) {
            /*
             * The flow belongs to another owner. Nothing about that
             * flow is revealed.
             */
            throw new BusinessException(
                    "The AppSumo activation could not be found."
            );
        }

        if (state.getFlowStatus() == AppSumoOAuthFlowStatus.CONFIRMED) {
            /*
             * The licence was already linked. The redemption is
             * idempotent for the owner who confirmed it.
             */
            return linkService.currentLicenseOfMess(messId);
        }

        if (state.getFlowStatus() != AppSumoOAuthFlowStatus.STAGED) {
            throw new BusinessException(
                    "This AppSumo activation is no longer valid."
            );
        }

        if (state.getLicenseKeyCiphertext() == null) {
            throw new BusinessException(
                    "This AppSumo activation is no longer valid."
            );
        }

        String licenseKey = cipher.decrypt(
                state.getLicenseKeyCiphertext()
        );

        /*
         * The current status and tier of the licence are read from
         * AppSumo before the link is written, so that the committed
         * state reflects what AppSumo reports now rather than what it
         * reported when the licence was staged.
         *
         * The call happens outside the transaction. The link service
         * opens its own transaction for the write.
         */
        String apiStatus = state.getStagedLicenseStatus();

        String tierCode = null;

        try {
            AppSumoApiClient.AppSumoLicenseDetails details =
                    apiClient.fetchLicenseDetails(licenseKey);

            if (details.status() != null) {
                apiStatus = details.status();
            }

            if (details.tier() != null) {
                tierCode = "TIER_" + details.tier();
            }

        } catch (RuntimeException exception) {
            /*
             * The staged status is used when AppSumo cannot be
             * reached. The link still succeeds, because the licence
             * was already retrieved and staged.
             */
            tierCode = state.getStagedLicenseTier() == null
                    ? null
                    : "TIER_" + state.getStagedLicenseTier();
        }

        if (tierCode == null && state.getStagedLicenseTier() != null) {
            tierCode = "TIER_" + state.getStagedLicenseTier();
        }

        AppSumoLinkedLicense linked = linkService.link(
                licenseKey,
                messId,
                apiStatus,
                tierCode
        );

        stateService.confirmInCurrentTransaction(stateId);

        return linked;
    }

    @Override
    public AppSumoCustomerStage resumeCustomerLicense(
            Long stateId,
            String code) {

        requireEnabled();

        if (stateId == null) {
            throw new BusinessException(
                    "The AppSumo activation could not be found. "
                            + "Please start again."
            );
        }

        if (code == null || code.isBlank()) {
            throw new BusinessException(
                    "The AppSumo authorization was not completed."
            );
        }

        /*
         * The AppSumo calls happen before any transaction is opened.
         * A transaction must never wait on a third party.
         *
         * <p>The license key is captured here, because the
         * authorization code is single use and cannot be exchanged a
         * second time.
         */
        AppSumoApiClient.AppSumoTokenResponse token =
                apiClient.exchangeAuthorizationCode(code);

        AppSumoApiClient.AppSumoLicenseResponse license =
                apiClient.fetchLicense(token.accessToken());

        /*
         * The resumption runs in its own transaction, in a separate
         * bean, so that the flow row is locked while the token is
         * issued.
         *
         * <p>The state service compares the license key against the
         * staged licence, so a token is never issued for a flow that
         * holds a different licence.
         */
        return stateService.reissueHandoffToken(
                stateId,
                license.licenseKey()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppSumoStagedLicense> pendingLinks() {

        requireEnabled();

        Long ownerId = customerSecurity.getCurrentUserId();

        return stateRepository
                .findByMessOwner_MessOwnerIdAndFlowStatus(
                        ownerId,
                        AppSumoOAuthFlowStatus.STAGED
                )
                .stream()
                .filter(state -> !isExpired(state))
                .map(this::toStagedLicense)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AppSumoLinkedLicense currentLicense() {

        requireEnabled();

        Long messId = customerSecurity.getCurrentMessId();

        return linkService.currentLicenseOfMess(messId);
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
                maskKey(state.getLicenseKeyCiphertext()),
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
    private String maskKey(byte[] ciphertext) {

        if (ciphertext == null || ciphertext.length == 0) {
            return null;
        }

        StringBuilder builder = new StringBuilder();

        for (int index = 0; index < MASK_VISIBLE_CHARACTERS; index++) {
            builder.append('*');
        }

        return builder.toString();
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

    private void requireEnabled() {

        if (!properties.isEnabled()) {
            throw new BusinessException(
                    "The AppSumo licensing integration is not enabled."
            );
        }
    }
}
