package com.smartmess.backend.controller;

import java.time.Duration;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.dto.request.AppSumoLicenseConfirmRequest;
import com.smartmess.backend.dto.response.ApiResponse;
import com.smartmess.backend.dto.response.AppSumoLicenseResponse;
import com.smartmess.backend.dto.response.AppSumoPendingLicenseResponse;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkStart;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * The AppSumo account linking endpoints.
 *
 * <p>AppSumo initiates the OAuth redirect. The customer activates a
 * licence on AppSumo, AppSumo consents on the customer's behalf and
 * redirects to the configured OAuth Redirect URL with an
 * authorization code. The partner never constructs an authorization
 * URL.
 *
 * <p>The callback is reached by a browser redirect and therefore
 * carries no customer token. It correlates the callback with the
 * owner who started the flow through a ticket that is delivered in an
 * HttpOnly cookie, and it may only stage the licence. Linking happens
 * only through the confirmation endpoint, which requires the customer
 * token.
 *
 * <p>The ticket is never returned in a response body. It exists only
 * in the cookie, so it never reaches the client heap.
 */
@RestController
@RequestMapping("/api/appsumo")
public class AppSumoOAuthController {

    /*
     * The name of the cookie that carries the correlation ticket.
     */
    private static final String TICKET_COOKIE = "sm_oauth_ticket";

    /*
     * The path the cookie is scoped to.
     *
     * <p>The cookie is only ever sent to the AppSumo endpoints, so
     * it is not attached to any other request.
     */
    private static final String TICKET_COOKIE_PATH = "/api/appsumo";

    private final AppSumoOAuthService oauthService;

    private final AppSumoProperties properties;

    /*
     * The address of the Smart Mess frontend.
     *
     * <p>The browser is sent back to the frontend after the callback,
     * so that the owner can confirm the staged licence. The address
     * is configuration and not a constant, because the frontend is
     * deployed separately and its address is not the same in every
     * environment.
     */
    private final String frontendUrl;

    public AppSumoOAuthController(
            AppSumoOAuthService oauthService,
            AppSumoProperties properties,
            @org.springframework.beans.factory.annotation.Value(
                    "${app.frontend.url}") String frontendUrl) {

        this.oauthService = oauthService;
        this.properties = properties;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    /**
     * Starts a linking attempt.
     *
     * <p>The response carries no body. The correlation ticket is
     * delivered in a cookie, so that it never reaches the client
     * heap and cannot be read by a script on the page.
     */
    @PostMapping("/license/link/start")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<Void> startLink(
            HttpServletRequest request) {

        AppSumoLinkStart start = oauthService.startLink();

        ResponseCookie cookie = ResponseCookie.from(
                        TICKET_COOKIE,
                        start.ticket())
                .httpOnly(true)
                .secure(properties.isSecureCookies())
                .sameSite("Lax")
                .path(TICKET_COOKIE_PATH)
                .maxAge(Duration.ofMinutes(
                        properties.getOauthStateExpirationMinutes()
                ))
                .build();

        return ResponseEntity
                .status(HttpStatus.NO_CONTENT)
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .build();
    }

    /**
     * The AppSumo callback.
     *
     * <p>The endpoint is reachable without a customer token, because
     * the browser redirect that reaches it carries one. It may only
     * stage the licence. The licence is linked by the confirmation
     * endpoint, which requires the token.
     *
     * <p>The browser is redirected to the frontend once the licence
     * has been staged. The redirect carries the identifier of the
     * staged flow, which is an opaque database identifier. It never
     * carries the ticket or the license key.
     */
    @GetMapping("/oauth/callback")
    public ResponseEntity<Void> callback(
            @RequestParam(name = "code", required = false) String code,
            @RequestParam(name = "error", required = false) String error,
            HttpServletRequest request) {

        if (error != null && !error.isBlank()) {
            /*
             * The customer did not grant access. Nothing was staged,
             * so the browser is sent back to the settings page.
             */
            return redirectToSettings("cancelled");
        }

        String ticket = ticketFrom(request);

        if (ticket == null || ticket.isBlank()) {
            /*
             * The correlation ticket is missing, so the callback cannot
             * be tied to an owner. The endpoint is not a sink for a
             * bare authorization code.
             */
            throw new com.smartmess.backend.exception.BusinessException(
                    "The AppSumo linking request could not be "
                            + "identified. Please start again."
            );
        }

        if (code == null || code.isBlank()) {
            throw new com.smartmess.backend.exception.BusinessException(
                    "The AppSumo authorization was not completed."
            );
        }

        oauthService.stageLicense(code, ticket);

        ResponseCookie cleared = ResponseCookie.from(
                        TICKET_COOKIE,
                        "")
                .httpOnly(true)
                .secure(properties.isSecureCookies())
                .sameSite("Lax")
                .path(TICKET_COOKIE_PATH)
                .maxAge(0)
                .build();

        /*
         * The browser goes back to the settings page of Smart Mess.
         * The licence is staged at this point and the owner has to
         * confirm it there. It is not linked yet.
         *
         * <p>The activation page is where the owner came from, so
         * sending the browser back there would start the whole flow
         * again.
         */
        return ResponseEntity
                .status(HttpStatus.FOUND)
                .location(
                        java.net.URI.create(
                                frontendUrl() + "?appsumo=staged"
                        )
                )
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    /**
     * The staged licences of the authenticated owner.
     */
    @GetMapping("/license/link/pending")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<ApiResponse<List<AppSumoPendingLicenseResponse>>>
            pendingLinks(HttpServletRequest request) {

        List<AppSumoPendingLicenseResponse> pending =
                oauthService.pendingLinks()
                        .stream()
                        .map(this::toPendingResponse)
                        .toList();

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Pending AppSumo licences fetched successfully.",
                        request.getRequestURI(),
                        pending
                )
        );
    }

    /**
     * Confirms a staged licence.
     *
     * <p>The endpoint requires the customer token, so only the owner
     * who started the flow can link the licence. It never issues a
     * customer token, because linking is not a login.
     */
    @PostMapping("/license/link/confirm")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<ApiResponse<AppSumoLicenseResponse>> confirmLink(
            @Valid @RequestBody AppSumoLicenseConfirmRequest requestBody,
            HttpServletRequest request) {

        if (requestBody == null || requestBody.stateId() == null) {
            throw new com.smartmess.backend.exception.BusinessException(
                    "The AppSumo linking request could not be identified."
            );
        }

        AppSumoLinkedLicense linked = oauthService.confirmLink(
                requestBody.stateId()
        );

        return ResponseEntity.ok(
                ApiResponse.success(
                        "The AppSumo licence is linked to your mess.",
                        request.getRequestURI(),
                        toLicenseResponse(linked)
                )
        );
    }

    /**
     * The licence of the authenticated owner's mess.
     */
    @GetMapping("/license")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<ApiResponse<AppSumoLicenseResponse>> license(
            HttpServletRequest request) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "AppSumo licence fetched successfully.",
                        request.getRequestURI(),
                        toLicenseResponse(oauthService.currentLicense())
                )
        );
    }

    /**
     * Reads the correlation ticket from the request.
     *
     * <p>The ticket is only ever read from the cookie. It is never
     * accepted from a query parameter, because a query parameter
     * would travel through AppSumo and end up in its access logs and
     * in the Referer header of any request the page makes.
     */
    private String ticketFrom(HttpServletRequest request) {

        if (request.getCookies() == null) {
            return null;
        }

        for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
            if (TICKET_COOKIE.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }

        return null;
    }

    private String frontendUrl() {
        return frontendUrl;
    }

    private ResponseEntity<Void> redirectToSettings(String outcome) {

        return ResponseEntity
                .status(HttpStatus.FOUND)
                .location(
                        java.net.URI.create(
                                frontendUrl() + "?appsumo=" + outcome
                        )
                )
                .build();
    }

    private AppSumoPendingLicenseResponse toPendingResponse(
            AppSumoStagedLicense staged) {

        return new AppSumoPendingLicenseResponse(
                staged.stateId(),
                staged.maskedKey(),
                staged.status(),
                staged.tier(),
                staged.stagedAt(),
                staged.expiresAt()
        );
    }

    private AppSumoLicenseResponse toLicenseResponse(
            AppSumoLinkedLicense linked) {

        return new AppSumoLicenseResponse(
                linked.linked(),
                linked.status(),
                linked.tierCode(),
                linked.reconciled(),
                linked.maskedKey()
        );
    }
}
