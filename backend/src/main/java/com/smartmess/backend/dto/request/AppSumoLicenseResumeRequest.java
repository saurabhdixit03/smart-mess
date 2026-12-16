package com.smartmess.backend.dto.request;

/**
 * The resumption of a licence that was staged but never claimed.
 *
 * <p>A customer whose handoff credential was lost cannot recover it:
 * only a SHA-256 hash of the token was stored, so the original token
 * is unrecoverable by design. The resumption issues a fresh token for
 * the same staged licence instead, so the customer does not have to
 * buy another licence.
 *
 * <p>The resumption is guarded by the AppSumo account. The caller
 * authorises against AppSumo again, and the fresh token is issued only
 * when the licence key AppSumo returns is the same key that is already
 * staged on the flow. The AppSumo account is therefore the proof of
 * ownership, and a caller who authorises a different AppSumo account
 * cannot obtain a token for somebody else's staged licence.
 *
 * <p>The flow is not yet bound to an owner, so the identifier alone
 * must never be enough to claim it. It is a sequential database
 * identifier and could be enumerated, which is why the matching
 * AppSumo authorisation is required.
 *
 * @param stateId the identifier of the staged flow to resume.
 * @param code    the authorization code of a fresh AppSumo OAuth
 *                consent for the same licence.
 */
public record AppSumoLicenseResumeRequest(
        Long stateId,
        String code
) {
}
