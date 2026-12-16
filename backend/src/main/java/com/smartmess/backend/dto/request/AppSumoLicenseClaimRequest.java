package com.smartmess.backend.dto.request;

/**
 * The claim of a licence that a customer activated on AppSumo.
 *
 * <p>The handoff token arrives in the request body rather than in a
 * cookie. The cookie was the root cause of the production failure:
 * the claim is a cross site request, so the browser did not deliver
 * the SameSite=None handoff cookie, and the claim was refused with
 * {@code handoffCookiePresent=false}. A token in the body of an
 * authenticated request has no such dependency.
 *
 * <p>The token is never an authentication credential. The caller is
 * identified by the Bearer token of the session, and the handoff token
 * only identifies the staged licence that session may claim.
 *
 * @param handoffToken the single use token that identifies the staged
 *                     licence. It was delivered to the browser in the
 *                     URL fragment of the AppSumo callback redirect.
 */
public record AppSumoLicenseClaimRequest(
        String handoffToken
) {
}
