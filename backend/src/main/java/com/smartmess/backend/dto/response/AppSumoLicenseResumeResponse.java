package com.smartmess.backend.dto.response;

import java.time.LocalDateTime;

/**
 * The result of a resumption of a staged AppSumo licence.
 *
 * <p>The fresh handoff token is returned to the caller, which
 * delivers it to the browser in the URL fragment of the signup page.
 * A fragment is used because a browser never sends it to a server, so
 * the token does not travel in a request line, in a referer header
 * or in an access log.
 *
 * <p>The token is returned only once, in the response of the
 * resumption. It is not stored anywhere in the clear, and the
 * frontend removes it from the address bar as soon as it has read it.
 *
 * @param handoffToken the fresh single use token.
 * @param stateId      the identifier of the resumed flow.
 * @param expiresAt    when the fresh token stops being usable.
 */
public record AppSumoLicenseResumeResponse(
        String handoffToken,
        Long stateId,
        LocalDateTime expiresAt
) {
}
