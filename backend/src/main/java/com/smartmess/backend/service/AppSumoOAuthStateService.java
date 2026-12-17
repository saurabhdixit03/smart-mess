package com.smartmess.backend.service;

import com.smartmess.backend.service.AppSumoOAuthService.AppSumoCustomerStage;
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
     * Stages a licence for a customer who arrived through AppSumo.
     *
     * <p>AppSumo starts the OAuth flow, so the callback arrives
     * without a partner issued ticket and without a known owner. The
     * flow is therefore created here, already staged, with no owner
     * attached. The owner is bound later, when the customer has
     * signed up or logged in.
     *
     * <p>The returned token identifies the flow. Only its hash is
     * stored, so a leaked row cannot be redeemed.
     *
     * @param licenseKey the complete license key.
     * @param status     the license status AppSumo reported.
     * @param tier       the tier, when AppSumo reported one.
     * @return the handoff token and the identifier of the flow.
     */
    AppSumoCustomerStage stageForCustomer(
            String licenseKey,
            String status,
            Integer tier);


    /**
     * Binds a customer initiated flow to an owner.
     *
     * <p>The flow is locked, so two concurrent redemptions of the
     * same token cannot both bind it. A flow that is already bound is
     * refused, so a token cannot be redeemed twice.
     *
     * @param handoffToken the token handed to the browser.
     * @param ownerId      the owner who authenticated.
     * @param messId       the mess of that owner.
     * @return the identifier of the bound flow.
     */
    Long bindToOwner(
            String handoffToken,
            Long ownerId,
            Long messId);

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

    /**
     * Issues a fresh handoff token for a staged flow.
     *
     * <p>The flow is found by the licence the caller authorised
     * against AppSumo, not by an identifier the caller supplies. A
     * sequential identifier could be enumerated, and a customer has
     * no way of learning it.
     *
     * <p>Only an unbound flow is resumed. A flow that an owner has
     * already claimed belongs to that owner, and its credential is
     * never rotated.
     *
     * <p>The hash of the previous token is overwritten, so the previous
     * credential is dead the moment the new one exists. The staged
     * licence itself is untouched: the encrypted key and the lookup
     * hash of the licence are preserved, so no licence is duplicated
     * and no AppSumo call is needed.
     *
     * <p>The flow is locked, so two concurrent resumptions cannot both
     * issue a token, and the last one wins while the other token is
     * dead.
     *
     * @param stateId    the identifier of the staged flow, when the
     *                   caller knows it. It is only used to refuse a
     *                   request that names a different flow.
     * @param licenseKey the complete license key that AppSumo
     *                   returned for the caller.
     * @return the fresh handoff token and the expiry of the flow.
     */
    AppSumoCustomerStage reissueHandoffToken(
            Long stateId,
            String licenseKey);
}
