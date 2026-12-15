package com.smartmess.backend.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

/**
 * Verifies that the allowed origins are configuration.
 *
 * <p>The address of the frontend differs between the environments, so
 * the list of the origins that may reach the API cannot be a constant
 * of the code. The test runs against a context with its own list, so
 * it proves that the list is read and not hardcoded.
 *
 * <p>The credential isolation is proved at the same time. The
 * AppSumo paths may be reached with credentials and the other paths
 * may not, whatever the list holds.
 */
@SpringBootTest(properties = {
        "app.cors.allowed-origins=https://one.example.com,https://two.example.com",
        "app.appsumo.enabled=false",
        "app.seed-demo-data=false",
        "app.billing.automation.enabled=false",
        "app.mail.notifications.enabled=false",
        "app.cashfree.enabled=false"
})
@AutoConfigureMockMvc
class CorsAllowedOriginsIntegrationTest {

    private static final String FIRST_ORIGIN =
            "https://one.example.com";

    private static final String SECOND_ORIGIN =
            "https://two.example.com";

    private static final String UNKNOWN_ORIGIN =
            "https://not-allowed.example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CorsConfigurationSource corsConfigurationSource;

    /**
     * Every configured origin may reach the API.
     */
    @Test
    void everyConfiguredOriginMayReachTheApi() throws Exception {

        for (String origin : List.of(FIRST_ORIGIN, SECOND_ORIGIN)) {

            mockMvc.perform(
                    org.springframework.test.web.servlet.request
                            .MockMvcRequestBuilders
                            .options("/api/settings")
                            .header(HttpHeaders.ORIGIN, origin)
                            .header(
                                    HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                    "PUT"))
                    .andExpect(
                            org.springframework.test.web.servlet.result
                                    .MockMvcResultMatchers.header().string(
                                    HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                                    origin));
        }
    }

    /**
     * An origin that is not configured is refused.
     */
    @Test
    void anOriginThatIsNotConfiguredIsRefused() throws Exception {

        mockMvc.perform(
                org.springframework.test.web.servlet.request
                        .MockMvcRequestBuilders
                        .options("/api/settings")
                        .header(HttpHeaders.ORIGIN, UNKNOWN_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "PUT"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().doesNotExist(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    /**
     * The configured origins are the ones that are registered.
     */
    @Test
    void theConfiguredOriginsAreTheRegisteredOnes() {

        CorsConfiguration general = configurationFor("/api/settings");

        assertEquals(
                List.of(FIRST_ORIGIN, SECOND_ORIGIN),
                general.getAllowedOrigins(),
                "The registered origins must be the configured ones."
        );
    }

    /**
     * The credential isolation survives the change of the list.
     */
    @Test
    void theCredentialIsolationSurvivesTheConfiguredList()
            throws Exception {

        mockMvc.perform(
                org.springframework.test.web.servlet.request
                        .MockMvcRequestBuilders
                        .options("/api/appsumo/license/link/start")
                        .header(HttpHeaders.ORIGIN, FIRST_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "POST"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().string(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS,
                                "true"));

        mockMvc.perform(
                org.springframework.test.web.servlet.request
                        .MockMvcRequestBuilders
                        .options("/api/settings")
                        .header(HttpHeaders.ORIGIN, FIRST_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "PUT"))
                .andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.header().doesNotExist(
                                HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    /**
     * The configuration of a path.
     */
    private CorsConfiguration configurationFor(String path) {

        MockHttpServletRequest request = new MockHttpServletRequest();

        request.setRequestURI(path);

        CorsConfiguration configuration =
                corsConfigurationSource.getCorsConfiguration(request);

        assertTrue(
                configuration != null,
                "The path " + path + " must have a CORS configuration."
        );

        return configuration;
    }
}
