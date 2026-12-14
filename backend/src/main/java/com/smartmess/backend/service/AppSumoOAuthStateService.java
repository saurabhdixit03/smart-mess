package com.smartmess.backend.service;

import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;

/**
 * The state transitions of one AppSumo OAuth account linking flow.
 *
 * <p>The transitions are a separate service because each of them has
 * to run in its own transaction, and a transaction cannot be opened
 * by a method that calls another method of the same bean. The proxy
 * is bypassed on such a call, so the transaction would silently not
 * exist.
 */
public interface AppSumoOAuthStateService {

    /**
     * Starts a linking attempt for an owner.
     *
     * <p>The owner row is locked, so two concurrent attempts for the
     * same owner serialise. Any earlier actionable flow of the owner
     * is superseded, so that only one flow of an owner is ever
     * actionable.
     *
     * @param ownerId the owner who started the attempt.
     * @return the issued ticket and its expiry.
     */
    AppSumoOAuthService.AppSumoLinkStart start(Long ownerId);

    /**
     * Stages a licence against a pending flow.
     *
     * <p>The flow is locked, so two concurrent callbacks for the same
     * ticket cannot both stage. A flow that is already staged keeps
     * its staged licence, because the authorization code is single
     * use and cannot be exchanged a second time.
     *
     * @param ticket      the correlation ticket.
     * @param licenseKey  the complete license key.
     * @param status      the license status AppSumo reported.
     * @param tier        the tier, when AppSumo reported one.
     * @return the staged licence.
     */
    AppSumoStagedLicense stage(
            String ticket,
            String licenseKey,
            String status,
            Integer tier);

    /**
     * Confirms a staged flow after its licence was linked.
     *
     * <p>The method runs in the caller's transaction, so that the
     * confirmation and the licence are committed together. Confirming
     * it in a separate transaction would commit the confirmation
     * before the licence existed, and a concurrent confirmation would
     * then find the flow confirmed and return before the licence was
     * linked.
     *
     * @param stateId the identifier of the flow.
     */
    void confirmInCurrentTransaction(Long stateId);

    /**
     * Marks the staged flows of an owner that have expired.
     *
     * <p>The staged material is cleared, so that the encrypted key is
     * not retained longer than it has to be and the staged lookup
     * hash cannot block a later attempt.
     *
     * @return the number of flows that were cleared.
     */
    int clearExpiredStagedFlows();
}
