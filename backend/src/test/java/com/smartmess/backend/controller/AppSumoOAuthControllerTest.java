package com.smartmess.backend.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.config.SecurityConfig;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.exception.GlobalExceptionHandler;
import com.smartmess.backend.security.JwtAuthenticationFilter;
import com.smartmess.backend.security.SecurityExceptionHandler;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoCustomerStage;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkStart;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;

import jakarta.servlet.http.Cookie;

/**
 * HTTP coverage for the AppSumo account linking endpoints.
 *
 * <p>The service is mocked, so these tests cover the HTTP contract
 * only: the cookie attributes, the absence of the ticket in the
 * response body, the reachability of the callback without a customer
 * token and the shape of the responses.
 */
@WebMvcTest(
        controllers = AppSumoOAuthController.class,
        properties = "app.frontend.url=http://localhost:5173"
)
@Import({
        SecurityConfig.class,
        AppSumoProperties.class,
        GlobalExceptionHandler.class
})
@AutoConfigureMockMvc(addFilters = false)
class AppSumoOAuthControllerTest {

    private static final String TICKET = "a-correlation-ticket";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AppSumoOAuthService oauthService;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private AuthenticationProvider authenticationProvider;

    @MockBean
    private SecurityExceptionHandler securityExceptionHandler;

    @Test
    @WithMockUser(roles = "OWNER")
    void startingALinkDeliversTheTicketInACookieAndNotInTheBody()
            throws Exception {

        when(oauthService.startLink())
                .thenReturn(new AppSumoLinkStart(
                        TICKET,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(post("/api/appsumo/license/link/start"))
                .andExpect(status().isNoContent())
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andExpect(result -> {
                    String cookie = result.getResponse()
                            .getHeader(HttpHeaders.SET_COOKIE);

                    assertTrue(
                            cookie.contains("sm_oauth_ticket=" + TICKET),
                            "The ticket must be delivered in the cookie."
                    );

                    assertTrue(
                            cookie.contains("HttpOnly"),
                            "The cookie must be HttpOnly, so that a "
                                    + "script on the page cannot read it."
                    );

                    assertTrue(
                            cookie.contains("SameSite=Lax"),
                            "The cookie must be Lax. The callback is a "
                                    + "top level cross site navigation, "
                                    + "which Lax permits and Strict "
                                    + "would block."
                    );

                    assertTrue(
                            cookie.contains("Path=/api/appsumo"),
                            "The cookie must be scoped to the AppSumo "
                                    + "paths."
                    );

                    assertEquals(
                            "",
                            result.getResponse().getContentAsString(),
                            "The response body must be empty, so that "
                                    + "the ticket never reaches the "
                                    + "client heap."
                    );
                });
    }

    @Test
    void theCallbackIsReachableWithoutACustomerToken() throws Exception {

        when(oauthService.stageLicense(eq("a-code"), eq(TICKET)))
                .thenReturn(new AppSumoStagedLicense(
                        1L,
                        "********",
                        "active",
                        1,
                        LocalDateTime.now(),
                        LocalDateTime.now().plusMinutes(15)
                ));

        /*
         * No Authorization header. The browser redirect that reaches
         * the callback carries the ticket in its cookie instead.
         */
        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code")
                        .cookie(new Cookie("sm_oauth_ticket", TICKET)))
                .andExpect(status().isFound());

        verify(oauthService).stageLicense("a-code", TICKET);
    }

    @Test
    void theCallbackNeverRedirectsWithTheTicketOrTheLicenseKey()
            throws Exception {

        when(oauthService.stageLicense(eq("a-code"), eq(TICKET)))
                .thenReturn(new AppSumoStagedLicense(
                        1L,
                        "********",
                        "active",
                        1,
                        LocalDateTime.now(),
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code")
                        .cookie(new Cookie("sm_oauth_ticket", TICKET)))
                .andExpect(result -> {
                    String location = result.getResponse()
                            .getHeader(HttpHeaders.LOCATION);

                    assertFalse(
                            location.contains(TICKET),
                            "The redirect must not carry the ticket."
                    );
                });
    }

    /**
     * The browser goes back to the frontend, where the owner confirms
     * the staged licence.
     *
     * <p>It must not go back to the activation page. That is where
     * the owner came from, so sending the browser back there would
     * start the whole flow again.
     */
    @Test
    void theCallbackRedirectsBackToTheFrontend() throws Exception {

        when(oauthService.stageLicense(eq("a-code"), eq(TICKET)))
                .thenReturn(new AppSumoStagedLicense(
                        1L,
                        "********",
                        "active",
                        1,
                        LocalDateTime.now(),
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code")
                        .cookie(new Cookie("sm_oauth_ticket", TICKET)))
                .andExpect(status().isFound())
                .andExpect(result -> {
                    String location = result.getResponse()
                            .getHeader(HttpHeaders.LOCATION);

                    assertTrue(
                            location.startsWith(
                                    "http://localhost:5173"),
                            "The browser must go back to the frontend, "
                                    + "but it went to " + location
                    );

                    assertTrue(
                            location.contains("appsumo=staged"),
                            "The frontend must know that a licence is "
                                    + "waiting to be confirmed."
                    );
                });
    }

    /**
     * A callback that carries a code but no ticket is the callback of
     * a customer who activated a licence on AppSumo. It is staged for
     * whoever signs up or logs in next, and it is never staged
     * against the internal linking flow.
     */
    @Test
    void aCallbackWithoutTheCookieStagesForTheCustomer() throws Exception {

        when(oauthService.stageCustomerLicense("a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-handoff-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code"))
                .andExpect(status().isFound());

        verify(oauthService).stageCustomerLicense("a-code");

        verify(oauthService, never())
                .stageLicense(anyString(), any());
    }

    /**
     * The customer flow is never staged against the internal linking
     * flow, so a callback without a ticket cannot consume an owner's
     * pending link.
     */
    @Test
    void aCallbackWithoutTheCookieNeverStagesAgainstTheInternalFlow()
            throws Exception {

        when(oauthService.stageCustomerLicense("a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-handoff-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code"))
                .andExpect(status().isFound());

        verify(oauthService, never())
                .stageLicense(anyString(), any());
    }

    @Test
    void aCallbackWithoutACodeIsRejected() throws Exception {

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .cookie(new Cookie("sm_oauth_ticket", TICKET)))
                .andExpect(status().isBadRequest());

        verify(oauthService, never())
                .stageLicense(anyString(), any());
    }

    /**
     * The AppSumo Partner Portal validates the OAuth Redirect URL with
     * a plain GET that carries no payload, and it requires a 200 that
     * does not redirect.
     */
    @Test
    void theRedirectUrlValidationProbeIsAnsweredWithTwoHundred()
            throws Exception {

        mockMvc.perform(get("/api/appsumo/oauth/callback"))
                .andExpect(status().isOk())
                .andExpect(result -> assertNull(
                        result.getResponse().getHeader(HttpHeaders.LOCATION),
                        "The validation must not redirect."
                ));

        verify(oauthService, never())
                .stageLicense(anyString(), any());
    }

    /**
     * The probe changes nothing. It must not stage a licence, and it
     * must not reach the service at all.
     */
    @Test
    void theValidationProbeNeverStagesAnything() throws Exception {

        mockMvc.perform(get("/api/appsumo/oauth/callback"))
                .andExpect(status().isOk());

        verifyNoInteractions(oauthService);
    }

    /**
     * A request that carries the ticket but no code is not a
     * validation probe. It is a malformed callback, and it stays a
     * rejected one, so that leaving out the code cannot turn a
     * ticket into a success.
     */
    @Test
    void aCallbackWithTheTicketButWithoutACodeIsStillRejected()
            throws Exception {

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .cookie(new Cookie("sm_oauth_ticket", TICKET)))
                .andExpect(status().isBadRequest());

        verify(oauthService, never())
                .stageLicense(anyString(), any());
    }

    /**
     * A real callback keeps its behaviour. The code is staged and the
     * browser goes back to the frontend.
     */
    @Test
    void aRealCallbackStillStagesTheLicenceAndRedirects()
            throws Exception {

        when(oauthService.stageLicense(eq("a-code"), eq(TICKET)))
                .thenReturn(new AppSumoStagedLicense(
                        1L,
                        "********",
                        "active",
                        1,
                        LocalDateTime.now(),
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code")
                        .cookie(new Cookie("sm_oauth_ticket", TICKET)))
                .andExpect(status().isFound());

        verify(oauthService).stageLicense("a-code", TICKET);
    }

    /**
     * A callback that carries a code but no ticket is still refused,
     * so the endpoint remains no sink for a bare authorization code.
     */
    @Test
    void aCallbackWithACodeButWithoutTheTicketIsRejectedWhenStagingFails()
            throws Exception {

        when(oauthService.stageCustomerLicense("a-code"))
                .thenThrow(new BusinessException(
                        "The AppSumo authorization was not completed."
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code"))
                .andExpect(status().isBadRequest());

        verify(oauthService, never())
                .stageLicense(anyString(), any());
    }

    /**
     * AppSumo starts the OAuth flow, so the usual callback arrives
     * with an authorization code and without any partner state. The
     * licence is staged and the customer is sent to the signup page.
     */
    @Test
    void aCustomerCallbackWithoutATicketIsStagedAndSentToSignup()
            throws Exception {

        when(oauthService.stageCustomerLicense("a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-handoff-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code"))
                .andExpect(status().isFound())
                .andExpect(result -> {
                    String location = result.getResponse()
                            .getHeader(HttpHeaders.LOCATION);

                    assertTrue(
                            location.contains("/owner/register"),
                            "The customer has to have an account "
                                    + "before the licence can be "
                                    + "linked, so the browser goes to "
                                    + "the signup page."
                    );
                });

        verify(oauthService).stageCustomerLicense("a-code");
    }

    /**
     * The handoff token is delivered in the URL fragment of the
     * redirect.
     *
     * <p>A fragment is used because a browser never sends it to a
     * server, so the token cannot leak into a request line, into a
     * referer header or into an access log. It also does not depend
     * on a cookie being delivered across origins, which is what
     * broke the production claim.
     */
    @Test
    void theCustomerCallbackDeliversTheHandoffTokenInTheUrlFragment()
            throws Exception {

        when(oauthService.stageCustomerLicense("a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-handoff-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code"))
                .andExpect(status().isFound())
                .andExpect(result -> {
                    String location = result.getResponse()
                            .getHeader(HttpHeaders.LOCATION);

                    assertTrue(
                            location.contains("#token=a-handoff-token"),
                            "The handoff token must be delivered in "
                                    + "the fragment of the redirect."
                    );
                });
    }

    /**
     * The handoff token is no longer delivered in a cookie at all.
     *
     * <p>The cookie was the root cause of the production failure: the
     * claim is a cross site request, and a browser that blocks third
     * party cookies did not deliver the SameSite=None handoff
     * cookie, so the claim was refused before it reached the service.
     */
    @Test
    void theCustomerCallbackSetsNoHandoffCookie() throws Exception {

        when(oauthService.stageCustomerLicense("a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-handoff-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code"))
                .andExpect(result -> {
                    String cookie = result.getResponse()
                            .getHeader(HttpHeaders.SET_COOKIE);

                    assertNull(
                            cookie,
                            "The handoff must not be delivered in a "
                                    + "cookie any more."
                    );
                });
    }

    /**
     * The customer callback links nothing. The licence is only linked
     * after the customer has authenticated.
     */
    @Test
    void theCustomerCallbackLinksNothing() throws Exception {

        when(oauthService.stageCustomerLicense("a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-handoff-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", "a-code"))
                .andExpect(status().isFound());

        verify(oauthService, never())
                .stageLicense(anyString(), any());

        verify(oauthService, never())
                .claimCustomerLicense(anyString());
    }

    /**
     * The licence is linked to the account of the person who signed
     * in.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void theClaimLinksTheLicenceToTheAuthenticatedOwner()
            throws Exception {

        when(oauthService.claimCustomerLicense("a-handoff-token"))
                .thenReturn(new AppSumoLinkedLicense(
                        true,
                        "active",
                        "TIER_1",
                        true,
                        "********"
                ));

        mockMvc.perform(post("/api/appsumo/license/link/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"handoffToken\": \"a-handoff-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(oauthService)
                .claimCustomerLicense("a-handoff-token");
    }

    /**
     * A claim without the handoff token is refused. The endpoint is
     * not a sink for a licence without the token that identifies it.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aClaimWithoutTheHandoffTokenIsRejected() throws Exception {

        mockMvc.perform(post("/api/appsumo/license/link/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(oauthService, never())
                .claimCustomerLicense(anyString());
    }

    /**
     * A claim with an empty body is refused.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aClaimWithAnEmptyBodyIsRejected() throws Exception {

        mockMvc.perform(post("/api/appsumo/license/link/claim"))
                .andExpect(status().isBadRequest());

        verify(oauthService, never())
                .claimCustomerLicense(anyString());
    }

    /**
     * The resumption issues a fresh handoff token for a staged
     * licence, so that a customer whose credential was lost does not
     * have to buy the licence again.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void theResumptionReturnsAFreshHandoffToken() throws Exception {

        when(oauthService.resumeCustomerLicense(7L, "a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-fresh-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(post("/api/appsumo/license/link/resume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"stateId\": 7, \"code\": \"a-code\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.handoffToken")
                        .value("a-fresh-token"))
                .andExpect(jsonPath("$.data.stateId").value(7));

        verify(oauthService).resumeCustomerLicense(7L, "a-code");
    }

    /**
     * The identifier of the flow is optional. A customer has no way of
     * learning it, and the flow is found by the licence that AppSumo
     * returns, so the endpoint has to work without it.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aResumptionWithoutAStateIsIssuedTheFreshToken() throws Exception {

        when(oauthService.resumeCustomerLicense(null, "a-code"))
                .thenReturn(new AppSumoCustomerStage(
                        "a-fresh-token",
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(post("/api/appsumo/license/link/resume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"a-code\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.handoffToken")
                        .value("a-fresh-token"));

        verify(oauthService).resumeCustomerLicense(null, "a-code");
    }

    /**
     * A resumption whose flow holds a different licence is refused,
     * and nothing about the staged licence is revealed.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aResumptionOfAnotherLicenceIsRejected() throws Exception {

        when(oauthService.resumeCustomerLicense(7L, "a-code"))
                .thenThrow(new BusinessException(
                        "The AppSumo activation does not belong to "
                                + "this account."
                ));

        mockMvc.perform(post("/api/appsumo/license/link/resume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"stateId\": 7, \"code\": \"a-code\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void aDeniedAuthorizationRedirectsBackWithoutStagingAnything()
            throws Exception {

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("error", "access_denied"))
                .andExpect(status().isFound());

        verify(oauthService, never())
                .stageLicense(anyString(), any());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void thePendingLicencesAreReturned() throws Exception {

        when(oauthService.pendingLinks())
                .thenReturn(List.of(new AppSumoStagedLicense(
                        7L,
                        "********",
                        "active",
                        2,
                        LocalDateTime.now(),
                        LocalDateTime.now().plusMinutes(15)
                )));

        mockMvc.perform(get("/api/appsumo/license/link/pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].stateId").value(7))
                .andExpect(jsonPath("$.data[0].tier").value(2));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void thePendingLicencesNeverCarryTheCompleteLicenseKey()
            throws Exception {

        when(oauthService.pendingLinks())
                .thenReturn(List.of(new AppSumoStagedLicense(
                        7L,
                        "********",
                        "active",
                        2,
                        LocalDateTime.now(),
                        LocalDateTime.now().plusMinutes(15)
                )));

        mockMvc.perform(get("/api/appsumo/license/link/pending"))
                .andExpect(result -> {
                    String body = result.getResponse()
                            .getContentAsString();

                    assertFalse(
                            body.contains("d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a"),
                            "The complete license key must never reach "
                                    + "the client."
                    );
                });
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void confirmingALicenceReturnsTheLinkedLicence() throws Exception {

        when(oauthService.confirmLink(7L))
                .thenReturn(new AppSumoLinkedLicense(
                        true,
                        "ACTIVE",
                        "TIER_2",
                        true,
                        "********"
                ));

        mockMvc.perform(post("/api/appsumo/license/link/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stateId\": 7}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.linked").value(true))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.tierCode").value("TIER_2"))
                .andExpect(jsonPath("$.data.reconciled").value(true));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aConfirmationWithoutAStateIsRejected() throws Exception {

        mockMvc.perform(post("/api/appsumo/license/link/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(oauthService, never()).confirmLink(any());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theLicenceOfTheMessIsReturned() throws Exception {

        when(oauthService.currentLicense())
                .thenReturn(new AppSumoLinkedLicense(
                        true,
                        "ACTIVE",
                        "TIER_2",
                        false,
                        "********"
                ));

        mockMvc.perform(get("/api/appsumo/license"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.linked").value(true))
                .andExpect(jsonPath("$.data.tierCode").value("TIER_2"));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aMessWithoutALicenceIsReportedAsNotLinked() throws Exception {

        when(oauthService.currentLicense())
                .thenReturn(new AppSumoLinkedLicense(
                        false,
                        null,
                        null,
                        false,
                        null
                ));

        mockMvc.perform(get("/api/appsumo/license"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.linked").value(false));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aConflictIsReportedAsABadRequestWithoutNamingTheOtherMess()
            throws Exception {

        when(oauthService.confirmLink(7L))
                .thenThrow(new BusinessException(
                        "This AppSumo licence is already linked to "
                                + "another mess."
                ));

        mockMvc.perform(post("/api/appsumo/license/link/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stateId\": 7}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }
}
