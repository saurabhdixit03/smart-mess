package com.smartmess.backend.service;

import java.util.List;

/**
 * The AppSumo OAuth account linking flow.
 *
 * <p>AppSumo initiates the OAuth redirect. The customer activates a
 * licence on AppSumo, AppSumo consents on the customer's behalf and
 * redirects to the configured OAuth Redirect URL with an
 * authorization code. The partner never constructs an authorization
 * URL and AppSumo never returns a partner generated state, so the
 * correlation between a callback and the owner who started it is
 * established by a ticket this service issues.
 *
 * <p>The flow has two stages. The callback exchanges the code and
 * stages the licence. The authenticated owner then confirms the
 * staged licence. The callback is reached by a browser redirect and
 * carries no customer token, so it must never be able to link a
 * licence on its own.
 */
public interface AppSumoOAuthService {

    /**
     * Starts a linking attempt for the authenticated owner.
     *
     * <p>The attempt is recorded against the owner and their mess, and
     * a single use correlation ticket is issued. The ticket is
     * returned to the caller, which delivers it to the browser in a
     * cookie.
     *
     * @return the issued ticket and its expiry.
     */
    AppSumoLinkStart startLink();

    /**
     * Handles the AppSumo callback.
     *
     * <p>The authorization code is exchanged and the licence is
     * retrieved and staged. Nothing is linked. The method never
     * issues a customer token, because linking is not a login.
     *
     * @param code         the authorization code from the redirect.
     * @param ticket       the correlation ticket the flow was started
     *                     with.
     * @return the staged licence.
     */
    AppSumoStagedLicense stageLicense(String code, String ticket);

    /**
     * Confirms a staged licence for the authenticated owner.
     *
     * <p>The licence is linked to the owner's mess in one
     * transaction. The confirmation is idempotent for a flow that was
     * already confirmed by the same owner.
     *
     * @param stateId the identifier of the staged flow.
     * @return the linked licence.
     */
    AppSumoLinkedLicense confirmLink(Long stateId);

    /**
     * The staged licences of the authenticated owner.
     *
     * <p>Only a flow that is staged and has not expired is returned,
     * because only such a flow can still be confirmed.
     *
     * @return the actionable staged licences.
     */
    List<AppSumoStagedLicense> pendingLinks();

    /**
     * The licence of the authenticated owner's mess, if it has one.
     *
     * @return the licence, or null when the mess has none.
     */
    AppSumoLinkedLicense currentLicense();

    /**
     * Handles the callback of a customer who activated a licence on
     * AppSumo.
     *
     * <p>AppSumo starts the OAuth flow, so the callback arrives
     * without a partner issued ticket and without a known owner. The
     * authorization code is exchanged, the licence is retrieved and
     * staged, and a single use handoff token is issued. Nothing is
     * linked, because the customer is not authenticated yet.
     *
     * @param code the authorization code from the redirect.
     * @return the staged licence and the handoff token.
     */
    AppSumoCustomerStage stageCustomerLicense(String code);

    /**
     * Links the licence of a customer initiated flow to the
     * authenticated owner's mess.
     *
     * <p>The method is called after the customer has signed up or
     * logged in. The handoff token identifies the staged licence, the
     * owner is taken from the authenticated session, and the licence
     * is linked to that owner's mess.
     *
     * <p>The token is single use. A second redemption of the same
     * token is refused, and the licence of another mess is refused by
     * the link service.
     *
     * @param handoffToken the token handed to the browser.
     * @return the linked licence.
     */
    AppSumoLinkedLicense claimCustomerLicense(String handoffToken);

    /**
     * Issues a fresh handoff token for a licence that was staged but
     * never claimed.
     *
     * <p>A customer whose handoff credential was lost cannot recover
     * it, because only a hash of the token was stored. The
     * resumption issues a new token for the same staged licence, so
     * the customer does not have to buy the licence again.
     *
     * <p>The caller authorises against AppSumo once more. The flow is
     * found by the licence key AppSumo returns, and the fresh token
     * is issued only for the flow that already holds that licence.
     * The AppSumo account is therefore the proof of ownership, and a
     * caller who authorises a different AppSumo account cannot obtain
     * a token for somebody else's staged licence.
     *
     * <p>The staged licence is not duplicated and the AppSumo licence
     * is not touched. Only the credential changes.
     *
     * @param stateId the identifier of the staged flow, when the
     *                caller knows it. It is only used to refuse a
     *                request that names a different flow.
     * @param code    the authorization code of a fresh AppSumo OAuth
     *                consent for the same licence.
     * @return the fresh handoff token and the expiry of the flow.
     */
    AppSumoCustomerStage resumeCustomerLicense(
            Long stateId,
            String code);

    /**
     * The result of starting a linking attempt.
     *
     * @param ticket    the single use correlation ticket.
     * @param expiresAt when the ticket stops being usable.
     */
    record AppSumoLinkStart(
            String ticket,
            java.time.LocalDateTime expiresAt
    ) {
    }

    /**
     * A licence that was staged for a customer who arrived through
     * AppSumo.
     *
     * <p>The flow is not bound to an owner yet. The customer has to
     * sign up or log in first, and only then is the licence linked.
     *
     * @param handoffToken the single use token that identifies the
     *                     flow in the browser.
     * @param stateId      the identifier of the flow.
     * @param expiresAt    when the handoff stops being usable.
     */
    record AppSumoCustomerStage(
            String handoffToken,
            Long stateId,
            java.time.LocalDateTime expiresAt
    ) {
    }

    /**
     * A licence that has been retrieved but not yet linked.
     *
     * <p>The complete license key is never part of the result. Only a
     * masked form of it is shown, so that a screen can identify the
     * licence without the key ever reaching the client.
     *
     * @param stateId  the identifier of the staged flow.
     * @param maskedKey the masked license key.
     * @param status   the license status reported by AppSumo.
     * @param tier     the tier, when AppSumo reported one.
     * @param stagedAt when the licence was staged.
     * @param expiresAt when the flow stops being usable.
     */
    record AppSumoStagedLicense(
            Long stateId,
            String maskedKey,
            String status,
            Integer tier,
            java.time.LocalDateTime stagedAt,
            java.time.LocalDateTime expiresAt
    ) {
    }

    /**
     * A licence that has been linked to a mess.
     *
     * @param linked       whether the licence is linked.
     * @param status       the license status.
     * @param tierCode     the tier code.
     * @param reconciled   whether an unmatched watermark was
     *                     transferred onto the linked key.
     * @param maskedKey    the masked license key.
     */
    record AppSumoLinkedLicense(
            boolean linked,
            String status,
            String tierCode,
            boolean reconciled,
            String maskedKey
    ) {
    }
}
