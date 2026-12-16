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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log =
            LoggerFactory.getLogger(AppSumoOAuthController.class);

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

    /*
     * The name of the cookie that carries the handoff token of a
     * customer who activated a licence on AppSumo.
     */
    private static final String HANDOFF_COOKIE = "sm_appsumo_handoff";

    /*
     * The path the handoff cookie is scoped to.
     *
     * <p>The cookie is only ever sent to the claiming endpoint, so
     * it is not attached to any other request.
     */
    private static final String HANDOFF_COOKIE_PATH =
            "/api/appsumo/license/link/claim";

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
     *
     * <p>A request that carries neither an authorization code nor an
     * error is the validation probe the Partner Portal sends before
     * it saves the OAuth Redirect URL. It is answered with a plain
     * 200 and nothing else, because the Portal requires a 200 that
     * does not redirect. The probe reaches no service and changes
     * nothing.
     *
     * <p>Two kinds of callback reach this endpoint. AppSumo starts
     * the OAuth flow, so the usual callback arrives with an
     * authorization code and without any partner state. The owner
     * is not known yet and the licence is staged for whoever signs
     * up or logs in next. The callback of an owner who started a
     * linking from the settings page carries the correlation ticket
     * in a cookie, and that flow keeps its existing behaviour.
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

        if (isBlank(code)) {
            /*
             * The AppSumo Partner Portal validates the OAuth Redirect
             * URL with a plain GET that carries no payload, and it
             * requires a 200 that does not redirect. The probe has no
             * authorization code, so it is not a callback and must
             * not be treated as one.
             *
             * <p>The probe also carries no ticket, because the ticket
             * only exists in the browser of an owner who started a
             * linking. A request that does carry the ticket is a
             * malformed callback and is still refused below, so a
             * stolen ticket cannot be turned into a success by
             * leaving out the code.
             *
             * <p>Nothing is staged, no state is consumed and no user
             * data changes, because the request never reaches the
             * service.
             */
            if (ticketFrom(request) == null) {
                return ResponseEntity.ok().build();
            }
        }

        String ticket = ticketFrom(request);

        if (ticket == null || ticket.isBlank()) {
            /*
             * AppSumo started the flow. The customer activated a
             * licence on AppSumo and AppSumo redirected here with an
             * authorization code. There is no partner issued ticket,
             * because the customer never visited the settings page.
             *
             * <p>The licence is staged and a single use handoff token
             * is issued. Nothing is linked, because the customer is
             * not authenticated yet. The token identifies the staged
             * licence for the signup or the login that follows, and
             * the licence is linked only after that.
             */
            log.info(
                    "AppSumo customer callback received; a licence "
                            + "will be staged for the customer.");

            return stageCustomerLicense(code);
        }

        if (code == null || code.isBlank()) {
            throw new com.smartmess.backend.exception.BusinessException(
                    "The AppSumo authorization was not completed."
            );
        }

        /*
         * The code is present and the ticket correlates this callback
         * with the owner who started the flow.
         */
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
     * Claims the licence of a customer who activated it on AppSumo.
     *
     * <p>The endpoint is reached after the customer has signed up or
     * logged in. The handoff token arrives in an HttpOnly cookie, so
     * it never reaches the client heap, and the owner is taken from
     * the authenticated session, so the licence is linked to the
     * account of the person who signed in.
     *
     * <p>The token is single use. A second claim of the same token is
     * refused, and a licence that already belongs to another mess is
     * refused by the link service.
     */
    @PostMapping("/license/link/claim")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<ApiResponse<AppSumoLicenseResponse>> claimLink(
            HttpServletRequest request) {

        String handoffToken = handoffFrom(request);

        /*
         * The claim was attempted. Only the fact that it was
         * attempted is logged, and whether the browser presented the
         * cookie. The token itself is never logged.
         *
         * <p>The presence of the cookie is the diagnostic that
         * matters. A missing cookie means the browser did not deliver
         * it, which is what a blocked third party cookie looks like.
         * A present cookie means the token was rejected by the
         * service, which is a different failure.
         */
        log.info(
                "AppSumo licence claim attempted; handoffCookiePresent={}.",
                handoffToken != null && !handoffToken.isBlank()
        );

        if (handoffToken == null || handoffToken.isBlank()) {
            throw new com.smartmess.backend.exception.BusinessException(
                    "The AppSumo activation could not be found. "
                            + "Please start again."
            );
        }

        AppSumoLinkedLicense linked;

        try {
            linked = oauthService.claimCustomerLicense(handoffToken);

        } catch (RuntimeException exception) {
            /*
             * The claim failed.
             *
             * <p>Neither the message nor the cause chain of the
             * failure is logged. A message is prose that a future
             * change could fill with a licence key, and the cause
             * chain of a failure that reached the upstream API holds
             * the requested URI, which carries the licence key in its
             * path.
             *
             * <p>The type of the failure is logged instead. It is
             * enough to tell a rejected activation from an upstream
             * failure, and it cannot hold a value.
             */
            log.warn(
                    "AppSumo licence claim failed; type={}.",
                    exception.getClass().getSimpleName()
            );

            throw exception;
        }

        log.info(
                "AppSumo licence claim succeeded; linked={} status={}.",
                linked.linked(),
                linked.status()
        );

        /*
         * The token is cleared, so that the browser cannot present it
         * a second time. The attributes match the ones the cookie
         * was issued with, or the browser does not remove it.
         */
        ResponseCookie cleared = ResponseCookie.from(
                        HANDOFF_COOKIE,
                        "")
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .path(HANDOFF_COOKIE_PATH)
                .maxAge(0)
                .build();

        return ResponseEntity
                .ok()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .body(
                        ApiResponse.success(
                                "The AppSumo licence is linked to your mess.",
                                request.getRequestURI(),
                                toLicenseResponse(linked)
                        )
                );
    }

    /**
     * Reads the handoff token from the request.
     *
     * <p>The token is only ever read from the cookie. It is never
     * accepted from a query parameter, because a query parameter
     * would travel through AppSumo and end up in its access logs and
     * in the Referer header of any request the page makes.
     */
    private String handoffFrom(HttpServletRequest request) {

        if (request.getCookies() == null) {
            return null;
        }

        for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
            if (HANDOFF_COOKIE.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }

        return null;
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

    /**
     * Stages the licence of a customer who activated it on AppSumo.
     *
     * <p>The licence is staged and a single use handoff token is
     * issued. The token is delivered in an HttpOnly cookie, so a
     * script on the page cannot read it, and it is scoped to the
     * claiming endpoint, so it is not attached to any other request.
     *
     * <p>The browser goes to the signup page, because the customer
     * has to have an account before the licence can be linked to it.
     * A customer who already has an account logs in instead, and the
     * same token links the licence.
     *
     * <p>Nothing is linked here. The customer is not authenticated,
     * so there is no account to link the licence to.
     */
    private ResponseEntity<Void> stageCustomerLicense(String code) {

        AppSumoOAuthService.AppSumoCustomerStage staged;

        try {
            staged = oauthService.stageCustomerLicense(code);

        } catch (RuntimeException exception) {
            /*
             * The staging failed.
             *
             * <p>Neither the message nor the cause chain of the
             * failure is logged, for the same reason as in the claim.
             * The authorization code and the access token travel
             * through this call, and a failure of the upstream API
             * carries the requested URI in its cause chain.
             */
            log.warn(
                    "AppSumo customer licence staging failed; type={}.",
                    exception.getClass().getSimpleName()
            );

            throw exception;
        }

        /*
         * The licence was staged for a customer who has not
         * authenticated yet.
         *
         * <p>Only the fact that a flow was created and its identifier
         * are logged. The licence key, the handoff token and the
         * authorization code are never logged.
         */
        log.info(
                "AppSumo licence staged for a customer; stateId={} "
                        + "expiresAt={}.",
                staged.stateId(),
                staged.expiresAt()
        );

        /*
         * The handoff cookie is SameSite=None, because the frontend
         * and the backend are on different origins and the claim is a
         * cross site request. A Lax cookie is only sent on a top
         * level navigation, so it would not reach the claim endpoint.
         *
         * <p>SameSite=None is only accepted by a browser together
         * with Secure, so the cookie is secure whenever it is
         * SameSite=None.
         */
        ResponseCookie handoff = ResponseCookie.from(
                        HANDOFF_COOKIE,
                        staged.handoffToken())
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .path(HANDOFF_COOKIE_PATH)
                .maxAge(Duration.ofMinutes(
                        properties.getOauthStateExpirationMinutes()
                ))
                .build();

        return ResponseEntity
                .status(HttpStatus.FOUND)
                .location(
                        java.net.URI.create(
                                frontendUrl()
                                        + "/owner/register?appsumo=activate"
                        )
                )
                .header(HttpHeaders.SET_COOKIE, handoff.toString())
                .build();
    }

    /**
     * Checks that a request parameter carries a value.
     *
     * @return true when the value is null or contains only
     *         whitespace.
     */
    private boolean isBlank(String value) {
        return value == null || value.isBlank();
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
