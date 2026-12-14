package com.smartmess.backend.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;


/**
 * Verifies that the credentialed cross origin configuration is
 * isolated to the AppSumo endpoints.
 *
 * <p>The test runs against the real application context, so it
 * exercises the configuration that is actually deployed rather than a
 * stand in.
 *
 * <p>The ordering of the CORS registrations matters.
 * {@code UrlBasedCorsConfigurationSource} resolves a request against
 * the registered patterns in registration order and returns the first
 * match. It does not prefer the most specific pattern, so a general
 * pattern registered first would shadow the AppSumo one and the
 * credentialed response headers would never be sent.
 */
@SpringBootTest(properties = {
        "app.appsumo.enabled=false",
        "app.seed-demo-data=false",
        "app.billing.automation.enabled=false",
        "app.mail.notifications.enabled=false",
        "app.cashfree.enabled=false"
})
@AutoConfigureMockMvc
class AppSumoCorsIntegrationTest {

    private static final String FRONTEND_ORIGIN =
            "https://smart-mess-client.onrender.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CorsConfigurationSource corsConfigurationSource;

    @Test
    void theAppSumoPathsAreReachableWithCredentials() throws Exception {

        mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/appsumo/license/link/start")
                        .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "POST")
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                "authorization"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().string(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                                FRONTEND_ORIGIN))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().string(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS,
                                "true"));
    }

    @Test
    void theAppSumoCallbackIsReachableWithCredentials() throws Exception {

        mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/appsumo/oauth/callback")
                        .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "GET"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().string(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS,
                                "true"));
    }

    @Test
    void theAppSumoMappingIsNotShadowedByTheGeneralMapping()
            throws Exception {

        /*
         * This test fails if the two registrations are ever
         * reordered. The failure mode is otherwise a dropped
         * Set-Cookie, which surfaces as a callback that cannot find
         * its ticket rather than as a clear error.
         */
        mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/appsumo/license/link/start")
                        .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "POST"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().string(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS,
                                "true"));
    }

    @Test
    void aNonAppSumoPathIsNotReachableWithCredentials() throws Exception {

        mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/settings")
                        .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "PUT"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().string(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                                FRONTEND_ORIGIN))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().doesNotExist(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void anUnknownOriginIsRejected() throws Exception {

        mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/appsumo/license/link/start")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "POST"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().doesNotExist(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void theOriginsAreListedExplicitlyAndNeverAsAWildcard() {

        CorsConfiguration appSumo =
                configurationFor("/api/appsumo/license/link/start");

        assertNotNull(appSumo);

        assertFalse(
                appSumo.getAllowedOrigins().contains("*"),
                "A wildcard origin is rejected by the browser when "
                        + "credentials are allowed."
        );

        assertEquals(
                List.of(
                        "http://localhost:5173",
                        "https://smart-mess-client.onrender.com"),
                appSumo.getAllowedOrigins(),
                "The frontend origins must be named explicitly."
        );

        assertEquals(
                Boolean.TRUE,
                appSumo.getAllowCredentials(),
                "The AppSumo paths must accept credentials."
        );
    }

    @Test
    void theGeneralConfigurationDoesNotAcceptCredentials() {

        CorsConfiguration general =
                configurationFor("/api/settings");

        assertNotNull(general);

        assertEquals(
                Boolean.FALSE,
                general.getAllowCredentials(),
                "Only the AppSumo paths may be reached with "
                        + "credentials."
        );
    }

    @Test
    void aWildcardOriginWithCredentialsIsRefused() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(List.of("*"));
        configuration.setAllowCredentials(true);

        assertThrows(
                IllegalArgumentException.class,
                configuration::validateAllowCredentials,
                "Spring must refuse a wildcard origin together with "
                        + "credentials."
        );
    }

    /**
     * Resolves the configuration that applies to a path.
     */
    private CorsConfiguration configurationFor(String path) {

        org.springframework.mock.web.MockHttpServletRequest request =
                new org.springframework.mock.web.MockHttpServletRequest(
                        "OPTIONS",
                        path);

        request.addHeader(HttpHeaders.ORIGIN, FRONTEND_ORIGIN);

        return corsConfigurationSource.getCorsConfiguration(request);
    }
}
